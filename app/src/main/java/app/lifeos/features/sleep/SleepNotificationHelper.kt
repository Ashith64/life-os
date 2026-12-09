package app.lifeos.features.sleep

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.lifeos.MainActivity
import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.permissions.DeviceHealthChecker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SleepNotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun ensureChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Sleep Verification",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Morning sleep estimate Confirm/Edit prompts and midday reminders."
        }
        manager.createNotificationChannel(channel)
    }

    @SuppressLint("MissingPermission")
    fun showSleepPrompt(
        night: SleepNightEntity,
        isReminder: Boolean
    ): Boolean {
        if (!DeviceHealthChecker.hasPostNotifications(context)) {
            return false
        }
        ensureChannel()

        val zone = ZoneId.systemDefault()
        val bedFormatted = Instant.ofEpochMilli(night.bedTs)
            .atZone(zone)
            .format(TIME_FORMATTER)
        val wakeFormatted = Instant.ofEpochMilli(night.wakeTs)
            .atZone(zone)
            .format(TIME_FORMATTER)
        val durationFormatted = formatDuration((night.wakeTs - night.bedTs).coerceAtLeast(0L))

        val title = if (isReminder) {
            "Reminder: Verify last night's sleep"
        } else {
            "Sleep estimate ready ($durationFormatted)"
        }
        val body = "$bedFormatted – $wakeFormatted • Tap Confirm or Edit"

        val confirmIntent = Intent(context, SleepNotificationActionReceiver::class.java).apply {
            action = ACTION_CONFIRM_SLEEP
            putExtra(EXTRA_NIGHT_ID, night.id)
            putExtra(EXTRA_NIGHT_DATE, night.nightDate)
        }
        val confirmPendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_CONFIRM,
            confirmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val editIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_EDIT_SLEEP_DATE, night.nightDate)
        }
        val editPendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_EDIT,
            editIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(editPendingIntent)
            .addAction(0, "Confirm", confirmPendingIntent)
            .addAction(0, "Edit", editPendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_SLEEP_PROMPT, notification)
        return true
    }

    fun cancelNotification() {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_SLEEP_PROMPT)
    }

    private fun formatDuration(durationMs: Long): String {
        val totalMinutes = durationMs / 60_000L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours > 0L) "${hours}h ${minutes}m" else "${minutes}m"
    }

    companion object {
        const val CHANNEL_ID = "sleep_verification"
        const val NOTIFICATION_ID_SLEEP_PROMPT = 4101
        const val ACTION_CONFIRM_SLEEP = "app.lifeos.action.CONFIRM_SLEEP"
        const val EXTRA_NIGHT_ID = "extra_sleep_night_id"
        const val EXTRA_NIGHT_DATE = "extra_sleep_night_date"
        const val EXTRA_EDIT_SLEEP_DATE = "extra_edit_sleep_date"

        private const val REQUEST_CODE_CONFIRM = 4102
        private const val REQUEST_CODE_EDIT = 4103

        private val TIME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    }
}
