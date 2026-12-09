package app.lifeos.features.sleep

/**
 * Pure Kotlin gating logic for morning sleep Confirm/Edit notifications and midday reminders.
 */
object SleepPromptGate {

    fun minutesOfDay(hour: Int, minute: Int): Int =
        hour.coerceIn(0, 23) * 60 + minute.coerceIn(0, 59)

    fun shouldSendMorningPrompt(
        nowMinutesOfDay: Int,
        targetMinutesOfDay: Int,
        todayDate: String,
        lastNotifiedDate: String?,
        primaryNightVerified: Boolean
    ): Boolean {
        if (primaryNightVerified) return false
        if (lastNotifiedDate == todayDate) return false
        return nowMinutesOfDay >= targetMinutesOfDay
    }

    fun shouldSendMiddayReminder(
        nowMinutesOfDay: Int,
        targetMinutesOfDay: Int,
        todayDate: String,
        lastMiddayRemindedDate: String?,
        primaryNightVerified: Boolean
    ): Boolean {
        if (primaryNightVerified) return false
        if (lastMiddayRemindedDate == todayDate) return false
        return nowMinutesOfDay >= targetMinutesOfDay
    }
}
