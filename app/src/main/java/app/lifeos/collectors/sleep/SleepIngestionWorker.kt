package app.lifeos.collectors.sleep

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.lifeos.BuildConfig
import app.lifeos.core.db.LifeOsDatabase
import app.lifeos.core.db.dao.EventDao
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.sleep.SleepRepository
import app.lifeos.core.time.DayCutoff
import app.lifeos.features.sleep.SleepWakeupNotifier
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

@HiltWorker
class SleepIngestionWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val database: LifeOsDatabase,
    private val eventDao: EventDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val dayMirrorRegenerator: DayMirrorRegenerator,
    private val sleepRepository: SleepRepository,
    private val sleepWakeupNotifier: SleepWakeupNotifier
) : CoroutineWorker(appContext, params) {

    private val json: Json = EventEnvelope.DefaultJson

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val batchJson = inputData.getString(KEY_BATCH_JSON) ?: return@withContext Result.failure()

        try {
            val prefs = preferencesRepository.preferences.first()
            if (!prefs.sleepEnabled) {
                return@withContext Result.success()
            }

            val batch = json.decodeFromString<SleepIngestionBatch>(batchJson)
            if (batch.isEmpty) return@withContext Result.success()

            val cutoffHour = prefs.dayCutoffHour
            val zoneRules = ZoneId.systemDefault().rules
            val tzOffsetProvider: (Long) -> Int = { tsUtc ->
                zoneRules.getOffset(Instant.ofEpochMilli(tsUtc)).totalSeconds / 60
            }

            val envelopes = mutableListOf<EventEnvelope>()
            val affectedDates = mutableSetOf<String>()
            val segmentDates = mutableSetOf<String>()

            for (segment in batch.segments) {
                val ts = segment.endTs
                val tzOffsetMin = tzOffsetProvider(ts)
                val localDate = DayCutoff.deriveLocalDate(ts, tzOffsetMin, cutoffHour)
                val id = deterministicId(
                    "sleep_segment|${segment.startTs}|${segment.endTs}|${segment.status}"
                )
                envelopes.add(
                    EventEnvelope(
                        id = id,
                        tsUtc = ts,
                        tzOffsetMin = tzOffsetMin,
                        localDate = localDate,
                        stream = EventStreams.SLEEP_API,
                        type = TYPE_SLEEP_SEGMENT,
                        payload = json.encodeToJsonElement(segment),
                        source = SOURCE_SLEEP_API,
                        schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                        appVersion = BuildConfig.VERSION_NAME
                    )
                )
                affectedDates.add(localDate)
                segmentDates.add(localDate)
            }

            for (classify in batch.classifies) {
                val ts = classify.tsUtc
                val tzOffsetMin = tzOffsetProvider(ts)
                val localDate = DayCutoff.deriveLocalDate(ts, tzOffsetMin, cutoffHour)
                val id = deterministicId(
                    "sleep_classify|$ts|${classify.confidence}|${classify.motion}|${classify.light}"
                )
                envelopes.add(
                    EventEnvelope(
                        id = id,
                        tsUtc = ts,
                        tzOffsetMin = tzOffsetMin,
                        localDate = localDate,
                        stream = EventStreams.SLEEP_API,
                        type = TYPE_SLEEP_CLASSIFY,
                        payload = json.encodeToJsonElement(classify),
                        source = SOURCE_SLEEP_API,
                        schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                        appVersion = BuildConfig.VERSION_NAME
                    )
                )
                affectedDates.add(localDate)
            }

            val entities = envelopes.map { it.toEntity(json) }
            database.withTransaction {
                eventDao.insertAll(entities)
            }

            // Late Sleep API segments silently refine unverified auto nights (never confirmed/edited).
            for (date in segmentDates.sorted()) {
                sleepRepository.computeAndSaveNight(
                    nightDate = date,
                    onlyIfUnverifiedAuto = true
                )
            }

            for (date in (affectedDates - segmentDates).sorted()) {
                dayMirrorRegenerator.regenerateDay(date)
            }

            val nowMs = System.currentTimeMillis()
            val todayDate = DayCutoff.deriveLocalDate(nowMs, tzOffsetProvider(nowMs), cutoffHour)
            if (todayDate in segmentDates) {
                sleepWakeupNotifier.maybeNotifyForWakeup(todayDate = todayDate, nowUtcMs = nowMs)
            }

            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    private fun deterministicId(key: String): String =
        UUID.nameUUIDFromBytes(key.toByteArray(StandardCharsets.UTF_8)).toString()

    companion object {
        const val KEY_BATCH_JSON = "sleep_batch_json"
        const val TYPE_SLEEP_SEGMENT = "SLEEP_SEGMENT"
        const val TYPE_SLEEP_CLASSIFY = "SLEEP_CLASSIFY"
        const val SOURCE_SLEEP_API = "google_sleep_api"

        private const val MAX_RETRIES = 2
    }
}
