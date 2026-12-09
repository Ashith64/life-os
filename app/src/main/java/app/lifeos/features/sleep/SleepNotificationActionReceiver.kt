package app.lifeos.features.sleep

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf

/**
 * Handles the "Confirm" notification action without doing any Room DB work on the main thread.
 * Immediately cancels the notification and hands off confirmation to [SleepConfirmWorker].
 */
class SleepNotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != SleepNotificationHelper.ACTION_CONFIRM_SLEEP) return

        val nightId = intent.getLongExtra(SleepNotificationHelper.EXTRA_NIGHT_ID, -1L)
        val nightDate = intent.getStringExtra(SleepNotificationHelper.EXTRA_NIGHT_DATE).orEmpty()

        NotificationManagerCompat.from(context.applicationContext)
            .cancel(SleepNotificationHelper.NOTIFICATION_ID_SLEEP_PROMPT)

        if (nightId <= 0L && nightDate.isBlank()) return

        val request = OneTimeWorkRequestBuilder<SleepConfirmWorker>()
            .setInputData(
                workDataOf(
                    SleepConfirmWorker.KEY_NIGHT_ID to nightId,
                    SleepConfirmWorker.KEY_NIGHT_DATE to nightDate
                )
            )
            .build()

        WorkManager.getInstance(context.applicationContext).enqueue(request)
    }
}
