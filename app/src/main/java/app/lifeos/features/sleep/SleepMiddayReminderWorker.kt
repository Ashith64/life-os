package app.lifeos.features.sleep

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.sleep.SleepRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

@HiltWorker
class SleepMiddayReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val sleepRepository: SleepRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val sleepNotificationHelper: SleepNotificationHelper
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val prefs = preferencesRepository.preferences.first()
            val now = ZonedDateTime.now()
            val todayDate = now.toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE)
            val nowMinutes = SleepPromptGate.minutesOfDay(now.hour, now.minute)

            val primaryNight = sleepRepository.getPrimaryNightForDate(todayDate)
                ?: sleepRepository.computeAndSaveNight(
                    nightDate = todayDate,
                    onlyIfUnverifiedAuto = true
                )
                ?: return Result.success()

            val shouldRemind = SleepPromptGate.shouldSendMiddayReminder(
                nowMinutesOfDay = nowMinutes,
                targetMinutesOfDay = prefs.sleepMiddayMinutesOfDay,
                todayDate = todayDate,
                lastMiddayRemindedDate = prefs.lastSleepMiddayRemindedDate,
                primaryNightVerified = primaryNight.verified
            )

            if (shouldRemind) {
                val posted = sleepNotificationHelper.showSleepPrompt(
                    night = primaryNight,
                    isReminder = true
                )
                if (posted) {
                    preferencesRepository.setLastSleepMiddayRemindedDate(todayDate)
                }
            }

            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    private companion object {
        const val MAX_RETRIES = 2
    }
}
