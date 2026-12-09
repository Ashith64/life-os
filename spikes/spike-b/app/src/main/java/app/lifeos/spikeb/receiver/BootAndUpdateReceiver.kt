package app.lifeos.spikeb.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.lifeos.spikeb.data.SleepRegistrar
import app.lifeos.spikeb.data.SpikeBPrefs
import app.lifeos.spikeb.domain.LifecycleMarkerType
import app.lifeos.spikeb.domain.SleepLogFormatter
import app.lifeos.spikeb.domain.SleepLogStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

class BootAndUpdateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val markerType = when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED -> LifecycleMarkerType.BOOT_COMPLETED
            Intent.ACTION_MY_PACKAGE_REPLACED -> LifecycleMarkerType.MY_PACKAGE_REPLACED
            else -> return
        }

        val appContext = context.applicationContext
        val pendingResult = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        scope.launch {
            try {
                withTimeoutOrNull(GO_ASYNC_TIMEOUT_MS) {
                    val prefs = SpikeBPrefs(appContext)
                    val store = SleepLogStore(
                        File(appContext.filesDir, SleepLogStore.LOG_FILE_NAME)
                    )
                    val formatter = SleepLogFormatter()
                    val registrar = SleepRegistrar(
                        context = appContext,
                        prefs = prefs,
                        logStore = store,
                        formatter = formatter,
                        ioDispatcher = Dispatchers.IO
                    )

                    val wasRegistered = prefs.isRegistered()
                    val hasPermission = registrar.hasActivityRecognitionPermission()

                    if (wasRegistered && hasPermission) {
                        registrar.register(
                            mode = prefs.getPendingIntentMode(),
                            triggerMarker = markerType
                        )
                    } else {
                        val line = formatter.formatLifecycleMarker(
                            timestampUtcMs = System.currentTimeMillis(),
                            type = markerType,
                            detail = "reregister=skipped registered=$wasRegistered perm=$hasPermission"
                        )
                        store.appendLines(listOf(line))
                    }
                }
            } finally {
                pendingResult.finish()
                scope.cancel()
            }
        }
    }

    private companion object {
        const val GO_ASYNC_TIMEOUT_MS = 8_000L
    }
}
