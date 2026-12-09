package app.lifeos

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.lifeos.collectors.sleep.SleepApiRegistrar
import app.lifeos.collectors.usage.UsageWorkScheduler
import app.lifeos.features.sleep.SleepWorkScheduler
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
    }
}
