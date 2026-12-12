package app.lifeos.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.lifeos.core.prefs.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules periodic (unmetered Wi-Fi + charging) and manual expedited Google Drive backup work.
 *
 * Uses a dedicated IO-backed scope when reading DataStore connection state so callers such as
 * [app.lifeos.LifeOsApp] and [app.lifeos.collectors.sleep.SleepBootReceiver] never block Main.
 */
@Singleton
class DriveSyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: UserPreferencesRepository
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Checks persisted `driveConnected` state off the main thread and ensures periodic sync work
     * is scheduled if connected. Invokes [onComplete] in a `finally` block (used with `goAsync()`).
     */
    fun ensureScheduledIfConnected(onComplete: (() -> Unit)? = null) {
        scope.launch {
            try {
                val prefs = preferencesRepository.preferences.first()
                if (prefs.driveConnected) {
                    schedulePeriodicSync()
                }
            } catch (_: Exception) {
                // Best-effort scheduling on boot/launch; UI or next launch will retry.
            } finally {
                onComplete?.invoke()
            }
        }
    }

    /**
     * Enqueues unique periodic Drive backup on unmetered Wi-Fi when battery is not low,
     * with exponential backoff on transient failures.
     */
    fun schedulePeriodicSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<DriveSyncWorker>(
            PERIODIC_INTERVAL_HOURS,
            TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                INITIAL_BACKOFF_SECONDS,
                TimeUnit.SECONDS
            )
            .addTag(TAG_DRIVE_SYNC)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    /**
     * Enqueues a unique expedited one-time sync triggered by the user's "Sync now" action.
     */
    fun syncNow() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<DriveSyncWorker>()
            .setConstraints(constraints)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                INITIAL_BACKOFF_SECONDS,
                TimeUnit.SECONDS
            )
            .setInputData(workDataOf(DriveSyncWorker.KEY_MANUAL_SYNC to true))
            .addTag(TAG_DRIVE_SYNC)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            MANUAL_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    /**
     * Cancels scheduled Drive sync jobs when the user disconnects Google Drive.
     */
    fun cancelAllSyncWork() {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
        workManager.cancelUniqueWork(MANUAL_WORK_NAME)
    }

    companion object {
        const val PERIODIC_WORK_NAME = "lifeos_drive_periodic_sync"
        const val MANUAL_WORK_NAME = "lifeos_drive_manual_sync"
        const val TAG_DRIVE_SYNC = "drive_sync"
        private const val PERIODIC_INTERVAL_HOURS = 6L
        private const val INITIAL_BACKOFF_SECONDS = 30L
    }
}
