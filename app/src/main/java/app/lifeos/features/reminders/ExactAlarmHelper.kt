package app.lifeos.features.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

object ExactAlarmHelper {

    fun canScheduleExact(context: Context): Boolean {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
    }

    fun computeNextTriggerMillis(
        hour24: Int,
        minute: Int,
        forceNextDay: Boolean = false,
        now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())
    ): Long {
        val zone = now.zone
        var target = LocalDate.now(zone)
            .atTime(hour24.coerceIn(0, 23), minute.coerceIn(0, 59))
            .atZone(zone)
        if (forceNextDay || !target.isAfter(now)) {
            target = target.plusDays(1L)
        }
        return target.toInstant().toEpochMilli()
    }

    fun scheduleDailyAlarm(
        context: Context,
        reminderType: String,
        requestCode: Int,
        enabled: Boolean,
        hour24: Int,
        minute: Int,
        forceNextDay: Boolean = false
    ) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = "${ReminderAlarmReceiver.ACTION_TRIGGER_PREFIX}$reminderType"
            putExtra(ReminderAlarmReceiver.EXTRA_REMINDER_TYPE, reminderType)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        alarmManager.cancel(pendingIntent)
        if (!enabled) return

        val triggerAtMillis = computeNextTriggerMillis(
            hour24 = hour24,
            minute = minute,
            forceNextDay = forceNextDay
        )

        runCatching {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
        }.onFailure {
            runCatching {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
        }
    }
}
