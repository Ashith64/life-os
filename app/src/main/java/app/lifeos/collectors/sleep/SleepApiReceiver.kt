package app.lifeos.collectors.sleep

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.lifeos.core.model.EventEnvelope
import com.google.android.gms.location.SleepClassifyEvent
import com.google.android.gms.location.SleepSegmentEvent
import kotlinx.serialization.encodeToString

/**
 * Receives Google Sleep API broadcasts and hands off immediately to [SleepIngestionWorker].
 * Serializes incoming batches via unique work so concurrent broadcasts never race.
 * Performs zero Room database work inside [onReceive].
 */
class SleepApiReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return

        val hasSegments = SleepSegmentEvent.hasEvents(intent)
        val hasClassifies = SleepClassifyEvent.hasEvents(intent)
        if (!hasSegments && !hasClassifies) return

        val pendingResult = goAsync()
        try {
            val segments = if (hasSegments) {
                SleepSegmentEvent.extractEvents(intent).map { event ->
                    SleepSegmentPayload(
                        startTs = event.startTimeMillis,
                        endTs = event.endTimeMillis,
                        durationMs = event.segmentDurationMillis,
                        status = event.status
                    )
                }
            } else {
                emptyList()
            }

            val classifies = if (hasClassifies) {
                SleepClassifyEvent.extractEvents(intent).map { event ->
                    SleepClassifyPayload(
                        tsUtc = event.timestampMillis,
                        confidence = event.confidence,
                        motion = event.motion,
                        light = event.light
                    )
                }
            } else {
                emptyList()
            }

            val batch = SleepIngestionBatch(
                segments = segments,
                classifies = classifies
            )
            if (batch.isEmpty) return

            val encodedBatch = EventEnvelope.DefaultJson.encodeToString(batch)
            val request = OneTimeWorkRequestBuilder<SleepIngestionWorker>()
                .setInputData(
                    workDataOf(SleepIngestionWorker.KEY_BATCH_JSON to encodedBatch)
                )
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
        } finally {
            pendingResult.finish()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "sleep_api_ingestion"
    }
}
