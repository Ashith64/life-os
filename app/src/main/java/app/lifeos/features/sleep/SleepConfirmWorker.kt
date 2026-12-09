package app.lifeos.features.sleep

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.lifeos.core.sleep.SleepRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

@HiltWorker
class SleepConfirmWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val sleepRepository: SleepRepository
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val nightId = inputData.getLong(KEY_NIGHT_ID, -1L)
        val nightDate = inputData.getString(KEY_NIGHT_DATE).orEmpty()

        return try {
            val confirmed = if (nightId > 0L) {
                sleepRepository.confirmNight(nightId)
            } else if (nightDate.isNotBlank()) {
                val primary = sleepRepository.getPrimaryNightForDate(nightDate)
                if (primary != null) sleepRepository.confirmNight(primary.id) else null
            } else {
                null
            }

            if (confirmed != null || nightDate.isBlank()) {
                Result.success()
            } else {
                Result.success()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val KEY_NIGHT_ID = "night_id"
        const val KEY_NIGHT_DATE = "night_date"
        private const val MAX_RETRIES = 2
    }
}
