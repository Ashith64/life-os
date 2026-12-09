package app.lifeos.spikeb.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.lifeos.spikeb.data.SpikeBPrefs
import app.lifeos.spikeb.domain.LifecycleMarkerType
import app.lifeos.spikeb.domain.ReceiverHandoffMode
import app.lifeos.spikeb.domain.SleepClassifyData
import app.lifeos.spikeb.domain.SleepLogFormatter
import app.lifeos.spikeb.domain.SleepLogStore
import app.lifeos.spikeb.domain.SleepSegmentData
import app.lifeos.spikeb.domain.SleepSegmentStatus
import com.google.android.gms.location.SleepClassifyEvent
import com.google.android.gms.location.SleepSegmentEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

class SleepEventsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null || intent.action != ACTION_SLEEP_EVENTS) {
            return
        }

        val appContext = context.applicationContext
        val receivedAtUtcMs = System.currentTimeMillis()
        val prefs = SpikeBPrefs(appContext)
        val handoffMode = prefs.getHandoffMode()
        val flagMode = prefs.getPendingIntentMode()
        val formatter = SleepLogFormatter()

        val lines = mutableListOf<String>()

        if (SleepSegmentEvent.hasEvents(intent)) {
            val segments = SleepSegmentEvent.extractEvents(intent)
            for (segment in segments) {
                val data = SleepSegmentData(
                    startTimeMillis = segment.startTimeMillis,
                    endTimeMillis = segment.endTimeMillis,
                    status = mapSegmentStatus(segment.status),
                    receivedAtUtcMs = receivedAtUtcMs
                )
                lines.add(formatter.formatSegment(data, handoffMode))
            }
        }

        if (SleepClassifyEvent.hasEvents(intent)) {
            val classifications = SleepClassifyEvent.extractEvents(intent)
            for (classify in classifications) {
                val data = SleepClassifyData(
                    timestampMillis = classify.timestampMillis,
                    confidence = classify.confidence,
                    motion = classify.motion,
                    light = classify.light,
                    receivedAtUtcMs = receivedAtUtcMs
                )
                lines.add(formatter.formatClassify(data, handoffMode))
            }
        }

        if (lines.isEmpty()) {
            val extrasKeys = intent.extras?.keySet()?.sorted()?.joinToString(",")
                ?.ifEmpty { "none" } ?: "none"
            lines.add(
                formatter.formatLifecycleMarker(
                    timestampUtcMs = receivedAtUtcMs,
                    type = LifecycleMarkerType.EMPTY_INTENT_RECEIVED,
                    detail = "flag=${flagMode.label} handoff=${handoffMode.label} extras_keys=$extrasKeys"
                )
            )
        }

        when (handoffMode) {
            ReceiverHandoffMode.WORK_MANAGER -> {
                val request = OneTimeWorkRequestBuilder<SleepLogWriteWorker>()
                    .setInputData(
                        workDataOf(SleepLogWriteWorker.KEY_LOG_LINES to lines.toTypedArray())
                    )
                    .build()
                WorkManager.getInstance(appContext).enqueue(request)
            }

            ReceiverHandoffMode.GO_ASYNC -> {
                val pendingResult = goAsync()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                scope.launch {
                    try {
                        withTimeoutOrNull(GO_ASYNC_TIMEOUT_MS) {
                            val store = SleepLogStore(
                                File(appContext.filesDir, SleepLogStore.LOG_FILE_NAME)
                            )
                            store.appendLines(lines)
                        }
                    } finally {
                        pendingResult.finish()
                        scope.cancel()
                    }
                }
            }
        }
    }

    private fun mapSegmentStatus(status: Int): SleepSegmentStatus = when (status) {
        SleepSegmentEvent.STATUS_SUCCESSFUL -> SleepSegmentStatus.SUCCESSFUL
        SleepSegmentEvent.STATUS_MISSING_DATA -> SleepSegmentStatus.MISSING_DATA
        SleepSegmentEvent.STATUS_NOT_DETECTED -> SleepSegmentStatus.NOT_DETECTED
        else -> SleepSegmentStatus.UNKNOWN
    }

    companion object {
        const val ACTION_SLEEP_EVENTS = "app.lifeos.spikeb.ACTION_SLEEP_EVENTS"
        private const val GO_ASYNC_TIMEOUT_MS = 8_000L
    }
}
