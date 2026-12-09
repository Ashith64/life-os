package app.lifeos.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.lifeos.core.prefs.UserPreferencesRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.io.IOException

/**
 * Background worker that executes [DriveSyncCoordinator.syncNow].
 *
 * Retry policy:
 * - Retries with exponential backoff on transient [DriveHttpException.isRetryable],
 *   [IOException], or partial per-file failures (up to [MAX_RETRY_ATTEMPTS]).
 * - Stops immediately with [Result.failure] (no retry spam) when user consent is needed
 *   ([DriveResolutionRequiredException]) or when authorization fails with non-retryable HTTP errors.
 */
@HiltWorker
class DriveSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val coordinator: DriveSyncCoordinator,
    private val preferencesRepository: UserPreferencesRepository
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val isManualSync = inputData.getBoolean(KEY_MANUAL_SYNC, false)
        val prefs = preferencesRepository.preferences.first()
        if (!prefs.driveConnected && !isManualSync) {
            return Result.success()
        }

        return try {
            val summary = coordinator.syncNow()
            when {
                summary.failedCount == 0 -> Result.success()
                runAttemptCount < MAX_RETRY_ATTEMPTS -> Result.retry()
                else -> Result.failure()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: DriveResolutionRequiredException) {
            // Requires interactive consent in UI; never spam background retries.
            Result.failure()
        } catch (e: DriveHttpException) {
            if (e.isRetryable && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Result.retry()
            } else {
                Result.failure()
            }
        } catch (_: IOException) {
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Result.retry()
            } else {
                Result.failure()
            }
        } catch (_: Exception) {
            Result.failure()
        }
    }

    companion object {
        const val KEY_MANUAL_SYNC = "manual_sync"
        private const val MAX_RETRY_ATTEMPTS = 4
    }
}
