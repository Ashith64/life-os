package app.lifeos.features.sleep

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import app.lifeos.core.prefs.UserPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SleepWorkScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun ensureScheduled() {
        scheduleWorkers(
            morningHour = UserPreferences.DEFAULT_SLEEP_MORNING_HOUR,
            morningMinute = UserPreferences.DEFAULT_SLEEP_MORNING_MINUTE,
            middayHour = UserPreferences.DEFAULT_SLEEP_MIDDAY_HOUR,
            middayMinute = UserPreferences.DEFAULT_SLEEP_MIDDAY_MINUTE,
            policy = ExistingPeriodicWorkPolicy.KEEP
        )
    }

    fun reschedule(
        morningHour: Int,
        morningMinute: Int,
        middayHour: Int,
        middayMinute: Int
    ) {
        scheduleWorkers(
            morningHour = morningHour,
            morningMinute = morningMinute,
            middayHour = middayHour,
            middayMinute = middayMinute,
            policy = ExistingPeriodicWorkPolicy.UPDATE
        )
    }

    private fun scheduleWorkers(
        morningHour: Int,
        morningMinute: Int,
        middayHour: Int,
        middayMinute: Int,
        policy: ExistingPeriodicWorkPolicy
    ) {
        val now = ZonedDateTime.now()
        val morningDelayMs = computeInitialDelayMillis(morningHour, morningMinute, now)
        val middayDelayMs = computeInitialDelayMillis(middayHour, middayMinute, now)

        val workManager = WorkManager.getInstance(context)

        val morningRequest = PeriodicWorkRequestBuilder<SleepMorningWorker>(
            REPEAT_INTERVAL_HOURS,
            TimeUnit.HOURS
        )
            .setInitialDelay(morningDelayMs, TimeUnit.MILLISECONDS)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_MORNING_WORK_NAME,
            policy,
            morningRequest
        )

        val middayRequest = PeriodicWorkRequestBuilder<SleepMiddayReminderWorker>(
            REPEAT_INTERVAL_HOURS,
            TimeUnit.HOURS
        )
            .setInitialDelay(middayDelayMs, TimeUnit.MILLISECONDS)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_MIDDAY_WORK_NAME,
            policy,
            middayRequest
        )
    }

    companion object {
        private const val REPEAT_INTERVAL_HOURS = 24L
        const val UNIQUE_MORNING_WORK_NAME = "life_os_sleep_morning_prompt"
        const val UNIQUE_MIDDAY_WORK_NAME = "life_os_sleep_midday_reminder"

        fun computeInitialDelayMillis(
            targetHour: Int,
            targetMinute: Int,
            now: ZonedDateTime = ZonedDateTime.now()
        ): Long {
            val safeHour = UserPreferences.clampHour(targetHour)
            val safeMinute = UserPreferences.clampMinute(targetMinute)
            var nextRun = now.withHour(safeHour).withMinute(safeMinute).withSecond(0).withNano(0)
            if (!nextRun.isAfter(now)) {
                nextRun = nextRun.plusDays(1)
            }
            return Duration.between(now, nextRun).toMillis().coerceAtLeast(0L)
        }
    }
}
