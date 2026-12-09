package app.lifeos.features.sleep

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepPromptGateTest {

    private val today = "2026-12-09"
    private val yesterday = "2026-12-08"

    @Test
    fun morningPrompt_respectsTargetTimeAndIdempotency() {
        val target0800 = SleepPromptGate.minutesOfDay(8, 0)

        assertFalse(
            SleepPromptGate.shouldSendMorningPrompt(
                nowMinutesOfDay = SleepPromptGate.minutesOfDay(7, 59),
                targetMinutesOfDay = target0800,
                todayDate = today,
                lastNotifiedDate = yesterday,
                primaryNightVerified = false
            )
        )

        assertTrue(
            SleepPromptGate.shouldSendMorningPrompt(
                nowMinutesOfDay = SleepPromptGate.minutesOfDay(8, 0),
                targetMinutesOfDay = target0800,
                todayDate = today,
                lastNotifiedDate = yesterday,
                primaryNightVerified = false
            )
        )

        assertFalse(
            SleepPromptGate.shouldSendMorningPrompt(
                nowMinutesOfDay = SleepPromptGate.minutesOfDay(9, 15),
                targetMinutesOfDay = target0800,
                todayDate = today,
                lastNotifiedDate = today,
                primaryNightVerified = false
            )
        )

        assertFalse(
            SleepPromptGate.shouldSendMorningPrompt(
                nowMinutesOfDay = SleepPromptGate.minutesOfDay(8, 30),
                targetMinutesOfDay = target0800,
                todayDate = today,
                lastNotifiedDate = null,
                primaryNightVerified = true
            )
        )
    }

    @Test
    fun middayReminder_sendsOnlyWhenPastTargetUnverifiedAndNotYetReminded() {
        val target1230 = SleepPromptGate.minutesOfDay(12, 30)

        assertFalse(
            SleepPromptGate.shouldSendMiddayReminder(
                nowMinutesOfDay = SleepPromptGate.minutesOfDay(12, 29),
                targetMinutesOfDay = target1230,
                todayDate = today,
                lastMiddayRemindedDate = yesterday,
                primaryNightVerified = false
            )
        )

        assertTrue(
            SleepPromptGate.shouldSendMiddayReminder(
                nowMinutesOfDay = SleepPromptGate.minutesOfDay(12, 30),
                targetMinutesOfDay = target1230,
                todayDate = today,
                lastMiddayRemindedDate = yesterday,
                primaryNightVerified = false
            )
        )

        assertFalse(
            SleepPromptGate.shouldSendMiddayReminder(
                nowMinutesOfDay = SleepPromptGate.minutesOfDay(13, 0),
                targetMinutesOfDay = target1230,
                todayDate = today,
                lastMiddayRemindedDate = today,
                primaryNightVerified = false
            )
        )

        assertFalse(
            SleepPromptGate.shouldSendMiddayReminder(
                nowMinutesOfDay = SleepPromptGate.minutesOfDay(12, 45),
                targetMinutesOfDay = target1230,
                todayDate = today,
                lastMiddayRemindedDate = null,
                primaryNightVerified = true
            )
        )
    }
}
