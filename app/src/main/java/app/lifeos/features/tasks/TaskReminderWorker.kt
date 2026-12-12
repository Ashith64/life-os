package app.lifeos.features.tasks

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.lifeos.MainActivity
import app.lifeos.R
import app.lifeos.core.permissions.DeviceHealthChecker
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.tasks.TaskRepository
import app.lifeos.core.tasks.TaskStatus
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
class TaskReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val preferencesRepository: UserPreferencesRepository,
    private val taskRepository: TaskRepository,
    private val scheduler: TaskReminderScheduler
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = preferencesRepository.preferences.first()
        if (!prefs.taskReminderEnabled) {
            return@withContext Result.success()
        }

        val nowMs = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val tzOffsetMin = zone.rules.getOffset(Instant.ofEpochMilli(nowMs)).totalSeconds / 60
        val today = DayCutoff.deriveLocalDate(nowMs, tzOffsetMin, prefs.dayCutoffHour)

        taskRepository.ensureDayGenerated(today)
        val openTemplatesToday = taskRepository.observeInstancesForDate(today)
            .first()
            .filter { it.templateId != null && it.status == TaskStatus.OPEN }

        if (openTemplatesToday.isNotEmpty() && DeviceHealthChecker.hasPostNotifications(applicationContext)) {
            postDailyRitualNotification(applicationContext, openTemplatesToday.map { it.title })
        }

        // Schedule tomorrow's trigger at exact user-configured time
        scheduler.scheduleDaily(
            enabled = true,
            hour = prefs.taskReminderHour,
            minute = prefs.taskReminderMinute,
            forceNextDay = true
        )
        Result.success()
    }

    private fun postDailyRitualNotification(context: Context, titles: List<String>) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Daily Focus Rituals",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Scheduled reminders for your recurring daily task templates"
        }
        manager?.createNotificationChannel(channel)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summary = if (titles.size == 1) {
            titles.first()
        } else {
            "${titles.size} daily rituals ready: ${titles.take(3).joinToString(" • ")}"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.life_os_logo)
            .setContentTitle("Today's Focus Rituals")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(titles.joinToString("\n") { "• $it" }))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "lifeos_task_rituals"
        const val NOTIFICATION_ID = 4102
    }
}

@Singleton
class TaskReminderScheduler @Inject constructor(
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

        val request = OneTimeWorkRequestBuilder<TaskReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "lifeos_daily_task_reminder"
    }
}
