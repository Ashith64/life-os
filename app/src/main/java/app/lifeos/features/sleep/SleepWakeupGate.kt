package app.lifeos.features.sleep

import app.lifeos.core.db.entity.SleepNightEntity

/**
 * Pure Kotlin gating rules for automatic morning sleep wake-up confirmation prompts.
 */
object SleepWakeupGate {

    private const val MIN_MORNING_HOUR = 5
    private const val MAX_REMINDER_HOUR = 21

    fun shouldComputeMorningCandidate(
        sleepEnabled: Boolean,
        wakeupReminderEnabled: Boolean,
        lastNotifiedDate: String?,
        todayDate: String,
        localHour: Int
    ): Boolean {
        if (!sleepEnabled || !wakeupReminderEnabled) return false
        if (lastNotifiedDate == todayDate) return false
        return localHour in MIN_MORNING_HOUR..15
    }

    fun shouldNotifyWakeup(
        sleepEnabled: Boolean,
        wakeupReminderEnabled: Boolean,
        todayDate: String,
        night: SleepNightEntity?,
        lastNotifiedDate: String?,
        nowUtcMs: Long,
        localHour: Int,
        cutoffHour: Int
    ): Boolean {
        if (!sleepEnabled || !wakeupReminderEnabled) return false
        if (night == null || night.nap) return false
        if (night.nightDate != todayDate) return false
        if (night.verified && night.quality != null) return false
        if (lastNotifiedDate == todayDate) return false
        if (nowUtcMs < night.wakeTs) return false
        val startHour = maxOf(cutoffHour, MIN_MORNING_HOUR)
        return localHour in startHour until MAX_REMINDER_HOUR
    }
}
