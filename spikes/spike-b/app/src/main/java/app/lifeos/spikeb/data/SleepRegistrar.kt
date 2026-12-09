package app.lifeos.spikeb.data

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import app.lifeos.spikeb.domain.LifecycleMarkerType
import app.lifeos.spikeb.domain.PendingIntentMode
import app.lifeos.spikeb.domain.SleepLogFormatter
import app.lifeos.spikeb.domain.SleepLogStore
import app.lifeos.spikeb.receiver.SleepEventsReceiver
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.SleepSegmentRequest
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class SleepRegistrar(
    context: Context,
    private val prefs: SpikeBPrefs,
    private val logStore: SleepLogStore,
    private val formatter: SleepLogFormatter = SleepLogFormatter(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {

    private val appContext: Context = context.applicationContext

    fun hasActivityRecognitionPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACTIVITY_RECOGNITION
        ) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun register(
        mode: PendingIntentMode,
        triggerMarker: LifecycleMarkerType? = null
    ): Result<Unit> {
        val granted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACTIVITY_RECOGNITION
        ) == PackageManager.PERMISSION_GRANTED

        if (!granted) {
            val error = SecurityException("ACTIVITY_RECOGNITION permission not granted")
            appendMarker(
                type = LifecycleMarkerType.REGISTER_ERROR,
                detail = "flag=${mode.label} reason=permission_denied"
            )
            return Result.failure(error)
        }

        val client = ActivityRecognition.getClient(appContext)

        // Remove any existing registration using the opposite mutability flag so
        // toggling between FLAG_MUTABLE and FLAG_IMMUTABLE leaves only one active registration.
        val oppositeMode = if (mode == PendingIntentMode.MUTABLE) {
            PendingIntentMode.IMMUTABLE
        } else {
            PendingIntentMode.MUTABLE
        }
        runCatching {
            val oppositePi = buildPendingIntent(oppositeMode)
            client.removeSleepSegmentUpdates(oppositePi).awaitResult()
            oppositePi.cancel()
        }

        return try {
            val pendingIntent = buildPendingIntent(mode)
            client.requestSleepSegmentUpdates(
                pendingIntent,
                SleepSegmentRequest.getDefaultSleepSegmentRequest()
            ).awaitResult()

            prefs.setPendingIntentMode(mode)
            prefs.setRegistered(true)

            val marker = triggerMarker ?: LifecycleMarkerType.REGISTER_SUCCESS
            appendMarker(
                type = marker,
                detail = "flag=${mode.label} handoff=${prefs.getHandoffMode().label}"
            )
            Result.success(Unit)
        } catch (e: Exception) {
            appendMarker(
                type = LifecycleMarkerType.REGISTER_ERROR,
                detail = "flag=${mode.label} error=${e.javaClass.simpleName}: ${e.message ?: "unknown"}"
            )
            Result.failure(e)
        }
    }

    suspend fun unregister(): Result<Unit> {
        val client = ActivityRecognition.getClient(appContext)
        val errors = mutableListOf<Throwable>()

        for (mode in PendingIntentMode.entries) {
            val result = runCatching {
                val pendingIntent = buildPendingIntent(mode)
                client.removeSleepSegmentUpdates(pendingIntent).awaitResult()
                pendingIntent.cancel()
            }
            result.exceptionOrNull()?.let { errors.add(it) }
        }

        prefs.setRegistered(false)

        return if (errors.isEmpty()) {
            appendMarker(
                type = LifecycleMarkerType.UNREGISTER_SUCCESS,
                detail = "cleared=MUTABLE,IMMUTABLE"
            )
            Result.success(Unit)
        } else {
            val firstError = errors.first()
            appendMarker(
                type = LifecycleMarkerType.UNREGISTER_ERROR,
                detail = "error=${firstError.javaClass.simpleName}: ${firstError.message ?: "unknown"}"
            )
            Result.failure(firstError)
        }
    }

    private fun buildPendingIntent(mode: PendingIntentMode): PendingIntent {
        val intent = Intent(appContext, SleepEventsReceiver::class.java).apply {
            action = SleepEventsReceiver.ACTION_SLEEP_EVENTS
        }
        val requestCode = when (mode) {
            PendingIntentMode.MUTABLE -> REQUEST_CODE_MUTABLE
            PendingIntentMode.IMMUTABLE -> REQUEST_CODE_IMMUTABLE
        }
        val mutabilityFlag = when (mode) {
            PendingIntentMode.MUTABLE -> PendingIntent.FLAG_MUTABLE
            PendingIntentMode.IMMUTABLE -> PendingIntent.FLAG_IMMUTABLE
        }
        return PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or mutabilityFlag
        )
    }

    private suspend fun appendMarker(
        type: LifecycleMarkerType,
        detail: String? = null
    ) {
        val line = formatter.formatLifecycleMarker(
            timestampUtcMs = nowProvider(),
            type = type,
            detail = detail
        )
        withContext(ioDispatcher) {
            logStore.appendLines(listOf(line))
        }
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) {
                cont.resume(result)
            }
        }
        addOnFailureListener { exception ->
            if (cont.isActive) {
                cont.resumeWithException(exception)
            }
        }
        addOnCanceledListener {
            if (cont.isActive) {
                cont.cancel()
            }
        }
    }

    private companion object {
        const val REQUEST_CODE_MUTABLE = 1001
        const val REQUEST_CODE_IMMUTABLE = 1002
    }
}
