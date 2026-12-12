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
import app.lifeos.core.db.entity.TaskTemplateEntity
import app.lifeos.core.permissions.DeviceHealthChecker
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.tasks.TaskRecurrence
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
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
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
            .setContentTitle("Focus Ritual")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        return ForegroundInfo(FOREGROUND_NOTIFICATION_ID, notif)
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = preferencesRepository.preferences.first()
        val templateId = inputData.getLong(KEY_TEMPLATE_ID, -1L)

        val nowMs = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val tzOffsetMin = zone.rules.getOffset(Instant.ofEpochMilli(nowMs)).totalSeconds / 60
        val today = DayCutoff.deriveLocalDate(nowMs, tzOffsetMin, prefs.dayCutoffHour)
        taskRepository.ensureDayGenerated(today)

        if (templateId > 0L) {
            val template = taskRepository.getTemplateById(templateId)
            if (template == null || template.archived || !template.reminderEnabled) {
                scheduler.cancelTemplate(templateId)
                return@withContext Result.success()
            }

            val dayOfWeek = LocalDate.parse(today).dayOfWeek
            val isScheduledDay = template.recurrence != TaskRecurrence.WEEKDAYS ||
                (dayOfWeek != DayOfWeek.SATURDAY && dayOfWeek != DayOfWeek.SUNDAY)

            if (isScheduledDay && DeviceHealthChecker.hasPostNotifications(applicationContext)) {
                val todayInstance = taskRepository.observeInstancesForDate(today)
                    .first()
                    .firstOrNull { it.templateId == templateId }
                val isAlreadyDone = todayInstance?.status == TaskStatus.DONE ||
                    todayInstance?.status == TaskStatus.DONE_LATE

                val notificationId = TASK_NOTIFICATION_BASE_ID + (templateId % 500L).toInt()
                val title = template.title
                val body = if (isAlreadyDone) {
                    "Already completed today — keep going."
                } else {
                    "Daily focus ritual reminder"
                }
                postNotification(
                    context = applicationContext,
                    notificationId = notificationId,
                    title = title,
                    body = body,
                    expanded = body
                )
            }

            scheduler.scheduleTemplate(template = template, forceNextDay = true)
            return@withContext Result.success()
        }

        // Legacy fallback if fired without templateId
        if (!prefs.taskReminderEnabled) {
            return@withContext Result.success()
        }
        val openTemplatesToday = taskRepository.observeInstancesForDate(today)
            .first()
            .filter { it.templateId != null && it.status == TaskStatus.OPEN }
        if (openTemplatesToday.isNotEmpty() && DeviceHealthChecker.hasPostNotifications(applicationContext)) {
            postNotification(
                context = applicationContext,
                notificationId = FOREGROUND_NOTIFICATION_ID,
                title = "Today's Focus Rituals (${openTemplatesToday.size})",
                body = openTemplatesToday.take(3).joinToString(" • ") { it.title },
                expanded = openTemplatesToday.joinToString("\n") { "• ${it.title}" }
            )
        }
        Result.success()
    }

    private fun postNotification(
        context: Context,
        notificationId: Int,
        title: String,
        body: String,
        expanded: String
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
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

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
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }

    private fun ensureNotificationChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Daily Focus Rituals",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Personalized reminders for each recurring daily task ritual"
        }
        manager?.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "lifeos_task_rituals"
        const val KEY_TEMPLATE_ID = "extra_task_template_id"
        private const val FOREGROUND_NOTIFICATION_ID = 4102
        private const val TASK_NOTIFICATION_BASE_ID = 4200
    }
}

@Singleton
class TaskReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun scheduleTemplate(
        template: TaskTemplateEntity,
        forceNextDay: Boolean = false
    ) {
        if (template.id <= 0L) return
        val enabled = template.reminderEnabled && !template.archived
        ExactAlarmHelper.scheduleDailyAlarm(
            context = context,
            reminderType = "${ReminderAlarmReceiver.TYPE_TASK_PREFIX}${template.id}",
            requestCode = requestCodeFor(template.id),
            enabled = enabled,
            hour24 = template.reminderHour,
            minute = template.reminderMinute,
            forceNextDay = forceNextDay
        )
    }

    fun cancelTemplate(templateId: Long) {
        if (templateId <= 0L) return
        ExactAlarmHelper.scheduleDailyAlarm(
            context = context,
            reminderType = "${ReminderAlarmReceiver.TYPE_TASK_PREFIX}$templateId",
            requestCode = requestCodeFor(templateId),
            enabled = false,
            hour24 = 8,
            minute = 0
        )
    }

    fun syncAllTemplates(templates: List<TaskTemplateEntity>) {
        // Cancel legacy global alarm/work if present
        WorkManager.getInstance(context).cancelUniqueWork(LEGACY_WORK_NAME)
        ExactAlarmHelper.scheduleDailyAlarm(
            context = context,
            reminderType = ReminderAlarmReceiver.TYPE_TASK,
            requestCode = LEGACY_ALARM_REQUEST_CODE,
            enabled = false,
            hour24 = 8,
            minute = 0
        )

        for (template in templates) {
            scheduleTemplate(template)
        }
    }

    private fun requestCodeFor(templateId: Long): Int =
        60_000 + (templateId % 30_000L).toInt()

    companion object {
        private const val LEGACY_WORK_NAME = "lifeos_daily_task_reminder"
        private const val LEGACY_ALARM_REQUEST_CODE = 5102
    }
}
