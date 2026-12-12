package app.lifeos.features.tasks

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
import app.lifeos.core.permissions.DeviceHealthChecker
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.tasks.TaskRepository
import app.lifeos.core.tasks.TaskStatus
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
class TaskReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val preferencesRepository: UserPreferencesRepository,
    private val taskRepository: TaskRepository,
    private val scheduler: TaskReminderScheduler
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        ensureNotificationChannel(applicationContext)
        val notif: Notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.life_os_logo)
            .setContentTitle("Checking daily rituals")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notif)
    }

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
        val activeTemplatesCount = taskRepository.observeAllTemplates()
            .first()
            .count { !it.archived }

        if (DeviceHealthChecker.hasPostNotifications(applicationContext)) {
            postDailyRitualNotification(
                context = applicationContext,
                openTitles = openTemplatesToday.map { it.title },
                hasActiveTemplates = activeTemplatesCount > 0
            )
        }

        scheduler.scheduleDaily(
            enabled = true,
            hour = prefs.taskReminderHour,
            minute = prefs.taskReminderMinute,
            forceNextDay = true
        )
        Result.success()
    }

    private fun postDailyRitualNotification(
        context: Context,
        openTitles: List<String>,
        hasActiveTemplates: Boolean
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
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val (title, body, expanded) = when {
            openTitles.size == 1 -> Triple(
                "Today's Focus Ritual",
                openTitles.first(),
                openTitles.first()
            )
            openTitles.isNotEmpty() -> Triple(
                "Today's Focus Rituals (${openTitles.size})",
                openTitles.take(3).joinToString(" • "),
                openTitles.joinToString("\n") { "• $it" }
            )
            hasActiveTemplates -> Triple(
                "Daily Focus Rituals",
                "All today's rituals are done — tap to review.",
                "All today's rituals are done — tap to review."
            )
            else -> Triple(
                "Daily Focus Rituals",
                "Tap to add your first daily focus ritual.",
                "Tap to add your first daily focus ritual."
            )
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.life_os_logo)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expanded))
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
            "Daily Focus Rituals",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Scheduled reminders for your recurring daily task templates"
        }
        manager?.createNotificationChannel(channel)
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
        // Cancel any legacy delayed WorkManager job from earlier builds
        WorkManager.getInstance(context).cancelUniqueWork(LEGACY_WORK_NAME)

        ExactAlarmHelper.scheduleDailyAlarm(
            context = context,
            reminderType = ReminderAlarmReceiver.TYPE_TASK,
            requestCode = ALARM_REQUEST_CODE,
            enabled = enabled,
            hour24 = hour,
            minute = minute,
            forceNextDay = forceNextDay
        )
    }

    companion object {
        private const val LEGACY_WORK_NAME = "lifeos_daily_task_reminder"
        private const val ALARM_REQUEST_CODE = 5102
    }
}
