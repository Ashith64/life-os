package app.lifeos.collectors.sleep

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.lifeos.collectors.usage.UsageWorkScheduler
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.tasks.TaskRepository
import app.lifeos.features.journal.JournalReminderScheduler
import app.lifeos.features.tasks.TaskReminderScheduler
import app.lifeos.sync.DriveSyncScheduler
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Re-registers Google Sleep API updates, periodic workers, and exact daily reminder alarms
 * after reboot, app upgrade, clock change, timezone change, or exact-alarm permission change.
 */
@AndroidEntryPoint
class SleepBootReceiver : BroadcastReceiver() {

    @Inject
    lateinit var sleepApiRegistrar: SleepApiRegistrar

    @Inject
    lateinit var usageWorkScheduler: UsageWorkScheduler

    @Inject
    lateinit var driveSyncScheduler: DriveSyncScheduler

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var taskReminderScheduler: TaskReminderScheduler

    @Inject
    lateinit var taskRepository: TaskRepository

    @Inject
    lateinit var journalReminderScheduler: JournalReminderScheduler

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val allowed = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        if (!allowed) return

        sleepApiRegistrar.ensureRegistered()
        usageWorkScheduler.schedulePeriodicUsageCollector()
        usageWorkScheduler.scheduleNightlyRollupWorker()

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                val prefs = userPreferencesRepository.preferences.first()
                val templates = taskRepository.observeAllTemplates().first()
                taskReminderScheduler.syncAllTemplates(templates)
                journalReminderScheduler.scheduleDaily(
                    enabled = prefs.journalReminderEnabled,
                    hour = prefs.journalReminderHour,
                    minute = prefs.journalReminderMinute
                )
            }
            driveSyncScheduler.ensureScheduledIfConnected(
                onComplete = { pendingResult.finish() }
            )
        }
    }
}
