package app.lifeos.collectors.sleep

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import app.lifeos.core.permissions.DeviceHealthChecker
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.SleepSegmentRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Idempotently registers Google Sleep API updates using an explicit `FLAG_MUTABLE`
 * [PendingIntent] (verified in Spike B on Samsung Galaxy M35 5G).
 */
@Singleton
class SleepApiRegistrar @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun ensureRegistered() {
        registerIfPermitted(context)
    }

    companion object {
        private const val REQUEST_CODE = 4001

        @SuppressLint("MissingPermission")
        fun registerIfPermitted(context: Context) {
            val appContext = context.applicationContext
            if (!DeviceHealthChecker.hasActivityRecognition(appContext)) {
                return
            }

            // Explicit intent targeting SleepApiReceiver is required for FLAG_MUTABLE on Android 14+.
            val intent = Intent(appContext, SleepApiReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                appContext,
                REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )

            runCatching {
                ActivityRecognition.getClient(appContext)
                    .requestSleepSegmentUpdates(
                        pendingIntent,
                        SleepSegmentRequest.getDefaultSleepSegmentRequest()
                    )
                    .addOnSuccessListener {
                        // Registration is idempotent; no PII or noisy logging.
                    }
                    .addOnFailureListener {
                        // Fail silently; Phase 4 sleep engine safely falls back to inactivity gaps.
                    }
            }
        }
    }
}
