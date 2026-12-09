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
 * Retry & alert policy:
 * - Retries with exponential backoff on transient [DriveHttpException.isRetryable],
 *   [IOException], or partial per-file failures (up to [MAX_RETRY_ATTEMPTS]).
 * - Posts a [DriveSyncNotificationHelper] alert when authorization expires/needs consent,
 *   when a non-retryable failure occurs, or once retries are exhausted.
 * - Automatically cancels any active failure notification when a sync succeeds cleanly.
 */
@HiltWorker
class DriveSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val coordinator: DriveSyncCoordinator,
    private val preferencesRepository: UserPreferencesRepository,
    private val notificationHelper: DriveSyncNotificationHelper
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
                summary.failedCount == 0 -> {
                    notificationHelper.cancelBackupFailureNotification()
                    Result.success()
                }

                runAttemptCount < MAX_RETRY_ATTEMPTS -> {
                    Result.retry()
                }

                else -> {
                    val reason = summary.lastError
                        ?: "Backup finished with ${summary.failedCount} failed file(s). Tap to retry."
                    notificationHelper.showBackupFailureNotification(reason)
                    Result.failure()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: DriveResolutionRequiredException) {
            // Requires interactive consent in UI; never spam background retries.
            notificationHelper.showBackupFailureNotification(
                "Google Drive authorization expired or needs consent. Tap to reconnect."
            )
            Result.failure()
        } catch (e: DriveHttpException) {
            if (e.isRetryable && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Result.retry()
            } else {
                val reason = if (e.statusCode == HTTP_UNAUTHORIZED) {
                    "Google Drive authorization expired or needs consent. Tap to reconnect."
                } else {
                    "Google Drive backup failed (HTTP ${e.statusCode}). Tap to check Drive Backup."
                }
                notificationHelper.showBackupFailureNotification(reason)
                Result.failure()
            }
        } catch (_: IOException) {
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Result.retry()
            } else {
                notificationHelper.showBackupFailureNotification(
                    "Google Drive backup could not reach Drive after multiple retries. Tap to retry."
                )
                Result.failure()
            }
        } catch (_: Exception) {
            notificationHelper.showBackupFailureNotification(
                "Google Drive backup stopped unexpectedly. Tap to review Drive Backup."
            )
            Result.failure()
        }
    }

    companion object {
        const val KEY_MANUAL_SYNC = "manual_sync"
        private const val MAX_RETRY_ATTEMPTS = 4
        private const val HTTP_UNAUTHORIZED = 401
    }
}
