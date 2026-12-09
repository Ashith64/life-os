package app.lifeos.collectors.usage

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.lifeos.core.rollups.NightlyRollupWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UsageWorkScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun schedulePeriodicUsageCollector() {
        val periodicRequest = PeriodicWorkRequestBuilder<UsageCollectorWorker>(
            PERIODIC_INTERVAL_MINUTES,
            TimeUnit.MINUTES
        )
            .setInputData(
                workDataOf(
                    UsageCollectorWorker.KEY_SOURCE to UsageCollectorWorker.SOURCE_PERIODIC
                )
            )
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            periodicRequest
        )
    }

    fun scheduleNightlyRollupWorker() {
        val nightlyRequest = PeriodicWorkRequestBuilder<NightlyRollupWorker>(
            ROLLUP_INTERVAL_HOURS,
            TimeUnit.HOURS
        ).build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_NIGHTLY_ROLLUP_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            nightlyRequest
        )
    }

    fun enqueueImmediateCatchUp(source: String = UsageCollectorWorker.SOURCE_APP_OPEN) {
        val catchUpRequest = OneTimeWorkRequestBuilder<UsageCollectorWorker>()
            .setInputData(
                workDataOf(
                    UsageCollectorWorker.KEY_SOURCE to source
                )
            )
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_CATCHUP_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            catchUpRequest
        )
    }

    companion object {
        private const val PERIODIC_INTERVAL_MINUTES = 15L
        private const val ROLLUP_INTERVAL_HOURS = 24L
        const val UNIQUE_PERIODIC_WORK_NAME = "life_os_usage_collector_periodic"
        const val UNIQUE_NIGHTLY_ROLLUP_WORK_NAME = "life_os_nightly_rollup_periodic"
        const val UNIQUE_CATCHUP_WORK_NAME = "life_os_usage_collector_catchup"
    }
}
