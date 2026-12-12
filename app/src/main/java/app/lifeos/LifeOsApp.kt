package app.lifeos

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.lifeos.collectors.sleep.SleepApiRegistrar
import app.lifeos.collectors.usage.UsageWorkScheduler
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.tasks.TaskRepository
import app.lifeos.features.journal.JournalReminderScheduler
import app.lifeos.features.tasks.TaskReminderScheduler
import app.lifeos.sync.DriveSyncScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class LifeOsApp : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var usageWorkScheduler: UsageWorkScheduler

    @Inject
    lateinit var sleepApiRegistrar: SleepApiRegistrar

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

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        usageWorkScheduler.schedulePeriodicUsageCollector()
        usageWorkScheduler.scheduleNightlyRollupWorker()
        sleepApiRegistrar.ensureRegistered()
        driveSyncScheduler.ensureScheduledIfConnected()
        appScope.launch {
            val prefs = userPreferencesRepository.preferences.first()
            val templates = taskRepository.observeAllTemplates().first()
            taskReminderScheduler.syncAllTemplates(templates)
            journalReminderScheduler.scheduleDaily(
                enabled = prefs.journalReminderEnabled,
                hour = prefs.journalReminderHour,
                minute = prefs.journalReminderMinute
            )
        }
    }
}
