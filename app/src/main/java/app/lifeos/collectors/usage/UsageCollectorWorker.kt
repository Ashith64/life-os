package app.lifeos.collectors.usage

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class UsageCollectorWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val usageCollectorCoordinator: UsageCollectorCoordinator
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val source = inputData.getString(KEY_SOURCE) ?: SOURCE_PERIODIC
        val runResult = usageCollectorCoordinator.collectNow(source)
        return when {
            runResult.succeeded -> Result.success()
            runAttemptCount < MAX_RETRIES -> Result.retry()
            else -> Result.failure()
        }
    }

    companion object {
        const val KEY_SOURCE = "collector_source"
        const val SOURCE_PERIODIC = "periodic_worker"
        const val SOURCE_APP_OPEN = "app_open_catchup"
        const val SOURCE_MANUAL_DEBUG = "manual_debug"

        private const val MAX_RETRIES = 2
    }
}
