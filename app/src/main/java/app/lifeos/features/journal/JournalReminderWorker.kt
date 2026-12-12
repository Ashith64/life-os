package app.lifeos.features.journal

import android.Manifest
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
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.lifeos.MainActivity
import app.lifeos.R
import app.lifeos.core.journal.JournalRepository
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.time.DayCutoff
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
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

        if (!hasWrittenToday) {
            postJournalReminderNotification(applicationContext)
        }

        scheduler.scheduleDaily(
            enabled = true,
            hour = prefs.journalReminderHour,
            minute = prefs.journalReminderMinute,
            forceNextDay = true
        )
        Result.success()
    }

    private fun postJournalReminderNotification(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Journal Reminder",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Daily reminder to capture your evening journal reflection."
        }
        manager?.createNotificationChannel(channel)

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

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.life_os_logo)
            .setContentTitle("Daily Journal Check-In")
            .setContentText("Take a minute to capture how today went.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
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
        val workManager = WorkManager.getInstance(context)
        if (!enabled) {
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }

        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        var target = LocalDate.now(zone)
            .atTime(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
            .atZone(zone)

        if (forceNextDay || !target.isAfter(now)) {
            target = target.plusDays(1L)
        }

        val delayMs = (target.toInstant().toEpochMilli() - now.toInstant().toEpochMilli())
            .coerceAtLeast(60_000L)

        val request = OneTimeWorkRequestBuilder<JournalReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "lifeos_daily_journal_reminder"
    }
}
