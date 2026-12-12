package app.lifeos.core.sleep

import android.app.AlarmManager
import android.content.Context
import android.os.BatteryManager
import androidx.room.withTransaction
import app.lifeos.collectors.health.HealthConnectReader
import app.lifeos.collectors.sleep.SleepClassifyPayload
import app.lifeos.collectors.sleep.SleepIngestionWorker
import app.lifeos.collectors.sleep.SleepSegmentPayload
import app.lifeos.core.db.LifeOsDatabase
import app.lifeos.core.db.dao.EventDao
import app.lifeos.core.db.dao.SleepNightDao
import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.model.toEnvelope
import app.lifeos.core.rollups.DailyRollupRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

object SleepRefinementPolicy {
    const val SOURCE_AUTO = "auto"
    const val SOURCE_HEALTH_CONNECT = "health_connect"
    const val SOURCE_EDITED = "edited"

    /**
     * A late Health Connect / Sleep API segment or re-estimation may silently refine a night only if
     * no row exists yet or the existing row is an unverified automatic estimate. Confirmed or edited
     * nights are never overwritten.
     */
    fun canRefineNight(existing: SleepNightEntity?): Boolean =
        existing == null || (!existing.verified && existing.source != SOURCE_EDITED)
}

@Singleton
class SleepRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: LifeOsDatabase,
    private val eventDao: EventDao,
    private val sleepNightDao: SleepNightDao,
    private val dailyRollupRepository: DailyRollupRepository,
    private val healthConnectReader: HealthConnectReader
) {
    private val json: Json = EventEnvelope.DefaultJson
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    fun observeNightsInRange(startDate: String, endDate: String): Flow<List<SleepNightEntity>> =
        sleepNightDao.observeNightsInRange(startDate, endDate)

    fun observeLatestPrimaryNight(): Flow<SleepNightEntity?> =
        sleepNightDao.observeLatestPrimaryNight()

    suspend fun getPrimaryNightForDate(nightDate: String): SleepNightEntity? =
        withContext(ioDispatcher) {
            sleepNightDao.getPrimaryNightForDate(nightDate)
        }

    suspend fun getById(nightId: Long): SleepNightEntity? =
        withContext(ioDispatcher) {
            sleepNightDao.getById(nightId)
        }

    /**
     * Estimates and persists sleep for [nightDate] using [SleepEngine] and learned calibration
     * offsets from verified primary nights, then rebuilds the day's rollup and day-file mirror.
     */
    suspend fun computeAndSaveNight(
        nightDate: String,
        onlyIfUnverifiedAuto: Boolean = false,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SleepNightEntity? = withContext(ioDispatcher) {
        val existingPrimary = sleepNightDao.getPrimaryNightForDate(nightDate)
        if (onlyIfUnverifiedAuto && !SleepRefinementPolicy.canRefineNight(existingPrimary)) {
            return@withContext existingPrimary
        }

        val (windowStart, windowEnd) = SleepEngine.deriveNightWindow(nightDate, zoneId.id)
        val hcSessions = healthConnectReader.readSleepSessions(windowStart, windowEnd)
            .filter { (it.endTs - it.startTs) >= SleepEngine.MIN_PRIMARY_NIGHT_MS }
        val longestHc = hcSessions.maxByOrNull { it.endTs - it.startTs }
        if (longestHc != null) {
            val savedHc = database.withTransaction {
                val currentPrimary = sleepNightDao.getPrimaryNightForDate(nightDate)
                if (!SleepRefinementPolicy.canRefineNight(currentPrimary)) {
                    return@withTransaction currentPrimary
                }
                sleepNightDao.deleteAutoNightsForDate(nightDate)
                val entity = SleepNightEntity(
                    id = currentPrimary?.id ?: 0L,
                    nightDate = nightDate,
                    bedTs = longestHc.startTs,
                    wakeTs = longestHc.endTs,
                    source = SleepRefinementPolicy.SOURCE_HEALTH_CONNECT,
                    confidence = 0.98f,
                    verified = false,
                    awakenings = 0,
                    nap = false,
                    engineVersion = SleepEngine.ENGINE_VERSION,
                    quality = currentPrimary?.quality
                )
                val id = sleepNightDao.upsert(entity)
                entity.copy(id = id)
            }
            dailyRollupRepository.rebuildDay(nightDate, regenerateMirror = true)
            return@withContext savedHc
        }

        val calibrationOffsets = computeLearnedCalibrationOffsets(zoneId)
        val input = buildEngineInput(
            nightDate = nightDate,
            zoneId = zoneId,
            calibrationOffsets = calibrationOffsets
        )
        val output = SleepEngine.estimate(input)

        val savedPrimary: SleepNightEntity? = database.withTransaction {
            val currentPrimary = sleepNightDao.getPrimaryNightForDate(nightDate)
            if (onlyIfUnverifiedAuto && !SleepRefinementPolicy.canRefineNight(currentPrimary)) {
                return@withTransaction currentPrimary
            }

            sleepNightDao.deleteAutoNightsForDate(nightDate)

            val primaryCandidate = output.primaryNight
            val insertedPrimary = if (primaryCandidate != null && SleepRefinementPolicy.canRefineNight(currentPrimary)) {
                val entity = SleepNightEntity(
                    nightDate = nightDate,
                    bedTs = primaryCandidate.bedTs,
                    wakeTs = primaryCandidate.wakeTs,
                    source = SleepRefinementPolicy.SOURCE_AUTO,
                    confidence = primaryCandidate.confidence,
                    verified = false,
                    awakenings = primaryCandidate.awakenings,
                    nap = false,
                    engineVersion = primaryCandidate.engineVersion,
                    quality = currentPrimary?.quality
                )
                val id = sleepNightDao.upsert(entity)
                entity.copy(id = id)
            } else {
                currentPrimary
            }

            for (nap in output.naps) {
                sleepNightDao.upsert(
                    SleepNightEntity(
                        nightDate = nightDate,
                        bedTs = nap.bedTs,
                        wakeTs = nap.wakeTs,
                        source = SleepRefinementPolicy.SOURCE_AUTO,
                        confidence = nap.confidence,
                        verified = false,
                        awakenings = nap.awakenings,
                        nap = true,
                        engineVersion = nap.engineVersion
                    )
                )
            }

            insertedPrimary
        }

        dailyRollupRepository.rebuildDay(nightDate, regenerateMirror = true)
        savedPrimary
    }

    suspend fun confirmNight(
        nightId: Long,
        quality: Int? = null
    ): SleepNightEntity? = withContext(ioDispatcher) {
        val existing = sleepNightDao.getById(nightId) ?: return@withContext null
        val sanitizedQuality = quality?.takeIf { it in 1..5 } ?: existing.quality
        val updated = existing.copy(
            verified = true,
            quality = sanitizedQuality
        )
        sleepNightDao.upsert(updated)
        dailyRollupRepository.rebuildDay(updated.nightDate, regenerateMirror = true)
        updated
    }

    suspend fun editNight(
        nightId: Long,
        bedTs: Long,
        wakeTs: Long,
        quality: Int? = null
    ): SleepNightEntity? = withContext(ioDispatcher) {
        require(wakeTs > bedTs) { "wakeTs must be after bedTs" }
        val existing = sleepNightDao.getById(nightId) ?: return@withContext null
        val sanitizedQuality = quality?.takeIf { it in 1..5 } ?: existing.quality
        val updated = existing.copy(
            bedTs = bedTs,
            wakeTs = wakeTs,
            source = SleepRefinementPolicy.SOURCE_EDITED,
            verified = true,
            confidence = 1.0f,
            quality = sanitizedQuality
        )
        sleepNightDao.upsert(updated)
        dailyRollupRepository.rebuildDay(updated.nightDate, regenerateMirror = true)
        updated
    }

    suspend fun upsertManualNight(
        nightDate: String,
        bedTs: Long,
        wakeTs: Long,
        quality: Int? = null
    ): SleepNightEntity = withContext(ioDispatcher) {
        require(wakeTs > bedTs) { "wakeTs must be after bedTs" }
        val existing = sleepNightDao.getPrimaryNightForDate(nightDate)
        val sanitizedQuality = quality?.takeIf { it in 1..5 } ?: existing?.quality
        val entity = if (existing != null) {
            existing.copy(
                bedTs = bedTs,
                wakeTs = wakeTs,
                source = SleepRefinementPolicy.SOURCE_EDITED,
                verified = true,
                confidence = 1.0f,
                quality = sanitizedQuality
            )
        } else {
            SleepNightEntity(
                nightDate = nightDate,
                bedTs = bedTs,
                wakeTs = wakeTs,
                source = SleepRefinementPolicy.SOURCE_EDITED,
                confidence = 1.0f,
                verified = true,
                awakenings = 0,
                nap = false,
                engineVersion = SleepEngine.ENGINE_VERSION,
                quality = sanitizedQuality
            )
        }
        val id = sleepNightDao.upsert(entity)
        val saved = entity.copy(id = id)
        dailyRollupRepository.rebuildDay(nightDate, regenerateMirror = true)
        saved
    }

    private suspend fun computeLearnedCalibrationOffsets(zoneId: ZoneId): SleepCalibrationOffsets {
        val verifiedNights = sleepNightDao.getRecentVerifiedPrimaryNights(CALIBRATION_LOOKBACK_NIGHTS)
        if (verifiedNights.size < SleepCalibrationEngine.MIN_VERIFIED_NIGHTS) {
            return SleepCalibrationOffsets(verifiedNightCount = verifiedNights.size)
        }

        val samples = mutableListOf<VerifiedNightCalibrationSample>()
        for (night in verifiedNights) {
            val uncalibratedInput = buildEngineInput(
                nightDate = night.nightDate,
                zoneId = zoneId,
                calibrationOffsets = SleepCalibrationOffsets()
            )
            val estimated = SleepEngine.estimate(uncalibratedInput).primaryNight ?: continue
            samples.add(
                VerifiedNightCalibrationSample(
                    estimatedBedTs = estimated.estimatedBedTs,
                    estimatedWakeTs = estimated.estimatedWakeTs,
                    confirmedBedTs = night.bedTs,
                    confirmedWakeTs = night.wakeTs,
                    nap = night.nap,
                    verified = night.verified
                )
            )
        }

        return SleepCalibrationEngine.computeOffsets(samples)
    }

    private suspend fun buildEngineInput(
        nightDate: String,
        zoneId: ZoneId,
        calibrationOffsets: SleepCalibrationOffsets
    ): SleepEngineInput {
        val zoneName = zoneId.id
        val (windowStart, windowEnd) = SleepEngine.deriveNightWindow(nightDate, zoneName)
        val napWindowEnd = LocalDate.parse(nightDate)
            .atTime(SleepEngine.NAP_WINDOW_END_HOUR, 0)
            .atZone(zoneId)
            .toInstant()
            .toEpochMilli()

        val queryStart = (windowStart - EVENT_QUERY_PADDING_MS).coerceAtLeast(0L)
        val queryEnd = maxOf(windowEnd, napWindowEnd)

        val screenEvents = eventDao
            .getByStreamAndTimeRange(EventStreams.SCREEN, queryStart, queryEnd)
            .map { it.toEnvelope(json) }

        val appSessions = eventDao
            .getByStreamAndTimeRange(EventStreams.APP_SESSION, queryStart, queryEnd)
            .map { it.toEnvelope(json) }

        val sleepApiEvents = eventDao
            .getByStreamAndTimeRange(EventStreams.SLEEP_API, queryStart, queryEnd)
            .map { it.toEnvelope(json) }

        val sleepApiSegments = mutableListOf<SleepApiSegmentInput>()
        val sleepApiClassifies = mutableListOf<SleepApiClassifyInput>()

        for (event in sleepApiEvents) {
            when (event.type) {
                SleepIngestionWorker.TYPE_SLEEP_SEGMENT -> {
                    runCatching {
                        json.decodeFromJsonElement<SleepSegmentPayload>(event.payload)
                    }.getOrNull()?.let { seg ->
                        sleepApiSegments.add(
                            SleepApiSegmentInput(
                                startTs = seg.startTs,
                                endTs = seg.endTs,
                                status = seg.status
                            )
                        )
                    }
                }

                SleepIngestionWorker.TYPE_SLEEP_CLASSIFY -> {
                    runCatching {
                        json.decodeFromJsonElement<SleepClassifyPayload>(event.payload)
                    }.getOrNull()?.let { cls ->
                        sleepApiClassifies.add(
                            SleepApiClassifyInput(
                                tsUtc = cls.tsUtc,
                                confidence = cls.confidence,
                                motion = cls.motion,
                                light = cls.light
                            )
                        )
                    }
                }
            }
        }

        val tzOffsetMinAtStart = zoneId.rules
            .getOffset(Instant.ofEpochMilli(windowStart))
            .totalSeconds / 60

        val nextAlarmTs = runCatching {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            alarmManager?.nextAlarmClock?.triggerTime?.takeIf {
                it in windowStart..(windowEnd + EVENT_QUERY_PADDING_MS)
            }
        }.getOrNull()

        val overnightCharging = runCatching {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            bm?.isCharging == true
        }.getOrDefault(false)

        return SleepEngineInput(
            nightDate = nightDate,
            windowStartTs = windowStart,
            windowEndTs = windowEnd,
            tzOffsetMinAtWindowStart = tzOffsetMinAtStart,
            screenEvents = screenEvents,
            appSessions = appSessions,
            sleepApiSegments = sleepApiSegments,
            sleepApiClassifies = sleepApiClassifies,
            calibrationOffsets = calibrationOffsets,
            zoneId = zoneName,
            nextAlarmTs = nextAlarmTs,
            overnightCharging = overnightCharging
        )
    }

    private companion object {
        const val CALIBRATION_LOOKBACK_NIGHTS = 30
        const val EVENT_QUERY_PADDING_MS = 2L * 3_600_000L
    }
}
