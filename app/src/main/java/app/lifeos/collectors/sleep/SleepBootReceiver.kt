package app.lifeos.collectors.sleep

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.lifeos.collectors.usage.UsageWorkScheduler
import app.lifeos.features.sleep.SleepWorkScheduler
import app.lifeos.sync.DriveSyncScheduler
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Re-registers Google Sleep API updates and periodic WorkManager schedules after
 * device reboot (`BOOT_COMPLETED`) or app upgrade (`MY_PACKAGE_REPLACED`).
 */
@AndroidEntryPoint
class SleepBootReceiver : BroadcastReceiver() {

    @Inject
    lateinit var sleepApiRegistrar: SleepApiRegistrar

    @Inject
    lateinit var usageWorkScheduler: UsageWorkScheduler

    @Inject
    lateinit var sleepWorkScheduler: SleepWorkScheduler

    @Inject
    lateinit var driveSyncScheduler: DriveSyncScheduler

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        sleepApiRegistrar.ensureRegistered()
        usageWorkScheduler.schedulePeriodicUsageCollector()
        usageWorkScheduler.scheduleNightlyRollupWorker()
        sleepWorkScheduler.ensureScheduled()

        val pendingResult = goAsync()
        driveSyncScheduler.ensureScheduledIfConnected(
            onComplete = { pendingResult.finish() }
        )
    }
}
