package app.lifeos

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.lifeos.collectors.sleep.SleepApiRegistrar
import app.lifeos.collectors.usage.UsageWorkScheduler
import app.lifeos.features.sleep.SleepWorkScheduler
import app.lifeos.sync.DriveSyncScheduler
import dagger.hilt.android.HiltAndroidApp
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
    lateinit var sleepWorkScheduler: SleepWorkScheduler

    @Inject
    lateinit var driveSyncScheduler: DriveSyncScheduler

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        usageWorkScheduler.schedulePeriodicUsageCollector()
        usageWorkScheduler.scheduleNightlyRollupWorker()
        sleepApiRegistrar.ensureRegistered()
        sleepWorkScheduler.ensureScheduled()
        driveSyncScheduler.ensureScheduledIfConnected()
    }
}
