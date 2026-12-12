package app.lifeos.features.journal

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.lifeos.MainActivity
import app.lifeos.R
import app.lifeos.core.journal.JournalRepository
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.time.DayCutoff
import app.lifeos.features.reminders.ExactAlarmHelper
import app.lifeos.features.reminders.ReminderAlarmReceiver
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@HiltWorker
class JournalReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val preferencesRepository: UserPreferencesRepository,
    private val journalRepository: JournalRepository,
    private val scheduler: JournalReminderScheduler
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        ensureNotificationChannel(applicationContext)
        val notif: Notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.life_os_logo)
            .setContentTitle("Daily Journal")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notif)
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = preferencesRepository.preferences.first()
        if (!prefs.journalReminderEnabled) {
            return@withContext Result.success()
        }

        val nowMs = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val tzOffsetMin = zone.rules.getOffset(Instant.ofEpochMilli(nowMs)).totalSeconds / 60
        val today = DayCutoff.deriveLocalDate(nowMs, tzOffsetMin, prefs.dayCutoffHour)

        val existingEntry = journalRepository.getEntryForDate(today)
        val hasWrittenToday = existingEntry != null &&
            (existingEntry.freeText.isNotBlank() || existingEntry.answers.length > 2)

        postJournalReminderNotification(applicationContext, hasWrittenToday)

        scheduler.scheduleDaily(
            enabled = true,
            hour = prefs.journalReminderHour,
            minute = prefs.journalReminderMinute,
            forceNextDay = true
        )
        Result.success()
    }

    private fun postJournalReminderNotification(
        context: Context,
        hasWrittenToday: Boolean
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        ensureNotificationChannel(context)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_JOURNAL, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val message = if (hasWrittenToday) {
            "Add a closing reflection or voice note for today."
        } else {
            "Take a quiet minute to capture how today went."
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.life_os_logo)
            .setContentTitle("Daily Journal Check-In")
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Journal Reminder",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Daily reminder to capture your journal reflection."
        }
        manager?.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "lifeos_journal_reminder"
        const val NOTIFICATION_ID = 4104
        const val EXTRA_OPEN_JOURNAL = "extra_open_journal"
    }
}

@Singleton
class JournalReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun scheduleDaily(
        enabled: Boolean,
        hour: Int,
        minute: Int,
        forceNextDay: Boolean = false
    ) {
        // Cancel any legacy delayed WorkManager job from earlier builds
        WorkManager.getInstance(context).cancelUniqueWork(LEGACY_WORK_NAME)

        ExactAlarmHelper.scheduleDailyAlarm(
            context = context,
            reminderType = ReminderAlarmReceiver.TYPE_JOURNAL,
            requestCode = ALARM_REQUEST_CODE,
            enabled = enabled,
            hour24 = hour,
            minute = minute,
            forceNextDay = forceNextDay
        )
    }

    companion object {
        private const val LEGACY_WORK_NAME = "lifeos_daily_journal_reminder"
        private const val ALARM_REQUEST_CODE = 5104
    }
}
