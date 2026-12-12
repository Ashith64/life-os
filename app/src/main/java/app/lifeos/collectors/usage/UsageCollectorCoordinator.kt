package app.lifeos.collectors.usage

import androidx.room.withTransaction
import app.lifeos.BuildConfig
import app.lifeos.collectors.health.HealthConnectReader
import app.lifeos.collectors.steps.StepsCollector
import app.lifeos.collectors.steps.StepsDeltaCalculator
import app.lifeos.collectors.steps.StepsPayload
import app.lifeos.core.apps.AppMetadataResolver
import app.lifeos.core.db.LifeOsDatabase
import app.lifeos.core.db.dao.EventDao
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.prefs.UserPreferences
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.rollups.DailyRollupRepository
import app.lifeos.core.sleep.SleepRepository
import app.lifeos.core.time.DayCutoff
import app.lifeos.features.sleep.SleepWakeupGate
import app.lifeos.features.sleep.SleepWakeupNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class HeartbeatPayload(
    @SerialName("source")
    val source: String,
    @SerialName("usage_event_count")
    val usageEventCount: Int,
    @SerialName("session_count")
    val sessionCount: Int,
    @SerialName("usage_access_granted")
    val usageAccessGranted: Boolean
)

data class UsageCollectionRunResult(
    val succeeded: Boolean,
    val usageEventsStored: Int = 0,
    val sessionsStored: Int = 0,
    val affectedDates: Set<String> = emptySet(),
    val errorSummary: String? = null
)

@Singleton
class UsageCollectorCoordinator @Inject constructor(
    private val database: LifeOsDatabase,
    private val eventDao: EventDao,
    private val usageStatsReader: UsageStatsReader,
    private val appMetadataResolver: AppMetadataResolver,
    private val batterySnapshotReader: BatterySnapshotReader,
    private val stepsCollector: StepsCollector,
    private val healthConnectReader: HealthConnectReader,
    private val collectorStateStore: CollectorStateStore,
    private val preferencesRepository: UserPreferencesRepository,
    private val dailyRollupRepository: DailyRollupRepository,
    private val dayMirrorRegenerator: DayMirrorRegenerator,
    private val sleepRepository: SleepRepository,
    private val sleepWakeupNotifier: SleepWakeupNotifier
) {
    private val mutex = Mutex()
    private val json: Json = EventEnvelope.DefaultJson

    suspend fun collectNow(source: String): UsageCollectionRunResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val runTs = System.currentTimeMillis()
            try {
                val previous = collectorStateStore.readSnapshot()
                val prefs = preferencesRepository.preferences.first()
                val cutoffHour = prefs.dayCutoffHour
                val zoneRules = ZoneId.systemDefault().rules
                val tzOffsetProvider: (Long) -> Int = { tsUtc ->
                    zoneRules.getOffset(Instant.ofEpochMilli(tsUtc)).totalSeconds / 60
                }

                val hasUsageAccess = usageStatsReader.hasUsageAccess()
                val queryStartMs = if (previous.watermarkTsUtc > 0L) {
                    (previous.watermarkTsUtc - WATERMARK_OVERLAP_MS).coerceAtLeast(0L)
                } else {
                    val midnightTodayMs = ZonedDateTime.now()
                        .toLocalDate()
                        .atStartOfDay(ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli()
                    (midnightTodayMs - PRE_MIDNIGHT_LOOKBACK_MS).coerceAtLeast(0L)
                }

                val rawEvents = if (hasUsageAccess) {
                    usageStatsReader.queryEvents(queryStartMs, runTs)
                } else {
                    emptyList()
                }

                val excludedPackages = buildSet {
                    addAll(UsageCollectorEngine.DEFAULT_EXCLUDED_PACKAGES)
                    usageStatsReader.getDefaultLauncherPackage()?.let(::add)
                }

                val engineOutput = UsageCollectorEngine.process(
                    rawEvents = rawEvents,
                    previousState = previous.openSessionState,
                    tzOffsetMinProvider = tzOffsetProvider,
                    cutoffHour = cutoffHour,
                    appVersion = BuildConfig.VERSION_NAME,
                    excludedPackages = excludedPackages,
                    checkpointTs = runTs
                )

                val gatedScreenEvents = if (prefs.screenEnabled) {
                    engineOutput.screenEvents
                } else {
                    emptyList()
                }
                val gatedSessionEvents = if (prefs.appSessionEnabled) {
                    engineOutput.appSessionEvents
                } else {
                    emptyList()
                }

                val runTzOffsetMin = tzOffsetProvider(runTs)
                val runLocalDate = DayCutoff.deriveLocalDate(runTs, runTzOffsetMin, cutoffHour)

                val batteryEvent = batterySnapshotReader.captureSnapshot(
                    nowUtcMs = runTs,
                    tzOffsetMin = runTzOffsetMin,
                    cutoffHour = cutoffHour,
                    appVersion = BuildConfig.VERSION_NAME
                )

                var nextStepBaseline: Long? = null
                var stepsEvent: EventEnvelope? = null
                if (prefs.stepsEnabled) {
                    // Always keep hardware step counter baseline current for continuity
                    val currentHardwareCounter = if (stepsCollector.hasRequiredPermission()) {
                        stepsCollector.readCurrentCounter()
                    } else {
                        null
                    }

                    val hasHcPermissions = healthConnectReader.hasAllPermissions()
                    if (hasHcPermissions) {
                        nextStepBaseline = currentHardwareCounter
                        val midnightTodayMs = ZonedDateTime.now()
                            .toLocalDate()
                            .atStartOfDay(ZoneId.systemDefault())
                            .toInstant()
                            .toEpochMilli()
                        val hcSteps = healthConnectReader.readStepsTotal(midnightTodayMs, runTs)
                        if (hcSteps != null && hcSteps > 0L) {
                            val recordedHcMax = eventDao.getByDate(runLocalDate)
                                .asSequence()
                                .filter { it.stream == EventStreams.STEPS && it.source == SOURCE_HEALTH_CONNECT }
                                .mapNotNull { entity ->
                                    runCatching {
                                        json.decodeFromString<StepsPayload>(entity.payload).sensorTotal
                                    }.getOrNull()
                                }
                                .maxOrNull() ?: 0L
                            val delta = (hcSteps - recordedHcMax).coerceAtLeast(0L).toInt()
                            if (delta > 0) {
                                stepsEvent = EventEnvelope(
                                    id = UUID.randomUUID().toString(),
                                    tsUtc = runTs,
                                    tzOffsetMin = runTzOffsetMin,
                                    localDate = runLocalDate,
                                    stream = EventStreams.STEPS,
                                    type = StepsCollector.TYPE_STEPS_DELTA,
                                    payload = json.encodeToJsonElement(
                                        StepsPayload(
                                            deltaSteps = delta,
                                            sensorTotal = hcSteps
                                        )
                                    ),
                                    source = SOURCE_HEALTH_CONNECT,
                                    schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                                    appVersion = BuildConfig.VERSION_NAME
                                )
                            }
                        }
                    } else if (currentHardwareCounter != null) {
                        val deltaResult = StepsDeltaCalculator.computeDelta(
                            currentCounter = currentHardwareCounter,
                            lastBaseline = previous.lastStepCounterValue
                        )
                        nextStepBaseline = deltaResult.nextBaseline
                        if (deltaResult.deltaSteps > 0) {
                            stepsEvent = EventEnvelope(
                                id = UUID.randomUUID().toString(),
                                tsUtc = runTs,
                                tzOffsetMin = runTzOffsetMin,
                                localDate = runLocalDate,
                                stream = EventStreams.STEPS,
                                type = StepsCollector.TYPE_STEPS_DELTA,
                                payload = json.encodeToJsonElement(
                                    StepsPayload(
                                        deltaSteps = deltaResult.deltaSteps,
                                        sensorTotal = currentHardwareCounter
                                    )
                                ),
                                source = source,
                                schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                                appVersion = BuildConfig.VERSION_NAME
                            )
                        }
                    }
                }

                val heartbeatEvent = EventEnvelope(
                    id = UUID.randomUUID().toString(),
                    tsUtc = runTs,
                    tzOffsetMin = runTzOffsetMin,
                    localDate = runLocalDate,
                    stream = EventStreams.HEARTBEAT,
                    type = TYPE_HEARTBEAT,
                    payload = json.encodeToJsonElement(
                        HeartbeatPayload(
                            source = source,
                            usageEventCount = gatedScreenEvents.size,
                            sessionCount = gatedSessionEvents.size,
                            usageAccessGranted = hasUsageAccess
                        )
                    ),
                    source = source,
                    schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                    appVersion = BuildConfig.VERSION_NAME
                )

                val allEnvelopes = buildList {
                    addAll(gatedScreenEvents)
                    addAll(gatedSessionEvents)
                    if (batteryEvent != null) add(batteryEvent)
                    if (stepsEvent != null) add(stepsEvent)
                    add(heartbeatEvent)
                }

                val entities = allEnvelopes.map { it.toEntity(json) }
                database.withTransaction {
                    eventDao.insertAll(entities)
                }

                val seenPackages = rawEvents.mapNotNull { it.packageName.takeIf { pkg -> pkg.isNotBlank() } }.distinct()
                if (seenPackages.isNotEmpty()) {
                    appMetadataResolver.resolveLabels(seenPackages)
                }

                val newWatermark = if (hasUsageAccess) {
                    maxOf(engineOutput.nextState.lastProcessedTs, runTs)
                } else {
                    previous.watermarkTsUtc
                }

                collectorStateStore.recordSuccess(
                    watermarkTsUtc = newWatermark,
                    openSessionState = engineOutput.nextState,
                    heartbeatTs = runTs,
                    runTs = runTs,
                    source = source,
                    lastStepCounterValue = nextStepBaseline
                )

                val affectedDates = buildSet {
                    gatedScreenEvents.forEach { add(it.localDate) }
                    gatedSessionEvents.forEach { add(it.localDate) }
                    batteryEvent?.let { add(it.localDate) }
                    stepsEvent?.let { add(it.localDate) }
                    add(heartbeatEvent.localDate)
                }

                for (date in affectedDates.sorted()) {
                    dailyRollupRepository.rebuildDay(date, regenerateMirror = false)
                    dayMirrorRegenerator.regenerateDay(date)
                }

                val localHour = Instant.ofEpochMilli(runTs).atZone(ZoneId.systemDefault()).hour
                if (
                    SleepWakeupGate.shouldComputeMorningCandidate(
                        sleepEnabled = prefs.sleepEnabled,
                        wakeupReminderEnabled = prefs.sleepWakeupReminderEnabled,
                        lastNotifiedDate = prefs.lastSleepWakeupPromptDate,
                        todayDate = runLocalDate,
                        localHour = localHour
                    )
                ) {
                    sleepRepository.computeAndSaveNight(
                        nightDate = runLocalDate,
                        onlyIfUnverifiedAuto = true
                    )
                    sleepWakeupNotifier.maybeNotifyForWakeup(
                        todayDate = runLocalDate,
                        nowUtcMs = runTs
                    )
                }

                UsageCollectionRunResult(
                    succeeded = true,
                    usageEventsStored = gatedScreenEvents.size,
                    sessionsStored = gatedSessionEvents.size,
                    affectedDates = affectedDates
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val safeError = e::class.java.simpleName.ifBlank { "CollectorException" }
                collectorStateStore.recordError(
                    runTs = runTs,
                    source = source,
                    error = safeError
                )
                UsageCollectionRunResult(
                    succeeded = false,
                    errorSummary = safeError
                )
            }
        }
    }

    companion object {
        const val TYPE_HEARTBEAT = "HEARTBEAT"
        const val SOURCE_HEALTH_CONNECT = "health_connect"
        private const val WATERMARK_OVERLAP_MS = 60_000L
        private const val PRE_MIDNIGHT_LOOKBACK_MS = 30L * 60L * 1_000L
    }
}
