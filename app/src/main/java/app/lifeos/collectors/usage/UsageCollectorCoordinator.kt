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
import app.lifeos.features.sleep.SleepNotificationHelper
import app.lifeos.features.sleep.SleepPromptGate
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
    private val sleepNotificationHelper: SleepNotificationHelper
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
                    val midnightTodayMs = ZonedDateTime.now()
                        .toLocalDate()
                        .atStartOfDay(ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli()
                    val hcSteps = healthConnectReader.readStepsTotal(midnightTodayMs, runTs)
                    if (hcSteps != null && hcSteps > 0L) {
                        val recordedToday = eventDao.getByDate(runLocalDate)
                            .asSequence()
                            .filter { it.stream == EventStreams.STEPS }
                            .sumOf { entity ->
                                runCatching {
                                    json.decodeFromString<StepsPayload>(entity.payload).deltaSteps
                                }.getOrDefault(0)
                            }
                        val delta = (hcSteps.toInt() - recordedToday).coerceAtLeast(0)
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
                                source = "health_connect",
                                schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                                appVersion = BuildConfig.VERSION_NAME
                            )
                        }
                    } else if (stepsCollector.hasRequiredPermission()) {
                        val currentStepCounter = stepsCollector.readCurrentCounter()
                        if (currentStepCounter != null) {
                            val deltaResult = StepsDeltaCalculator.computeDelta(
                                currentCounter = currentStepCounter,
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
                                            sensorTotal = currentStepCounter
                                        )
                                    ),
                                    source = source,
                                    schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                                    appVersion = BuildConfig.VERSION_NAME
                                )
                            }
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

                // Doze-resilient idempotent fallback for the morning sleep prompt.
                if (prefs.sleepEnabled) {
                    maybeRunMorningSleepFallback(prefs)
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

    private suspend fun maybeRunMorningSleepFallback(prefs: UserPreferences) {
        val now = ZonedDateTime.now()
        val todayCalendarDate = now.toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE)
        val nowMinutes = SleepPromptGate.minutesOfDay(now.hour, now.minute)

        val eligibleByTime = SleepPromptGate.shouldSendMorningPrompt(
            nowMinutesOfDay = nowMinutes,
            targetMinutesOfDay = prefs.sleepMorningMinutesOfDay,
            todayDate = todayCalendarDate,
            lastNotifiedDate = prefs.lastSleepNotifiedDate,
            primaryNightVerified = false
        )
        if (!eligibleByTime) return

        val primaryNight = sleepRepository.computeAndSaveNight(
            nightDate = todayCalendarDate,
            onlyIfUnverifiedAuto = true
        ) ?: return

        val shouldPost = SleepPromptGate.shouldSendMorningPrompt(
            nowMinutesOfDay = nowMinutes,
            targetMinutesOfDay = prefs.sleepMorningMinutesOfDay,
            todayDate = todayCalendarDate,
            lastNotifiedDate = prefs.lastSleepNotifiedDate,
            primaryNightVerified = primaryNight.verified
        )
        if (shouldPost) {
            val posted = sleepNotificationHelper.showSleepPrompt(
                night = primaryNight,
                isReminder = false
            )
            if (posted) {
                preferencesRepository.setLastSleepNotifiedDate(todayCalendarDate)
            }
        }
    }

    companion object {
        const val TYPE_HEARTBEAT = "HEARTBEAT"
        private const val WATERMARK_OVERLAP_MS = 60_000L
        private const val PRE_MIDNIGHT_LOOKBACK_MS = 30L * 60L * 1_000L
    }
}
