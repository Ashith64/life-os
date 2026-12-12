package app.lifeos.features.sleep

import app.lifeos.core.db.entity.SleepNightEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SleepWakeupGateTest {

    private val today = "2026-12-13"
    private val bedTs = Instant.parse("2026-12-12T17:30:00Z").toEpochMilli() // 23:00 IST
    private val wakeTs = Instant.parse("2026-12-13T01:30:00Z").toEpochMilli() // 07:00 IST

    private fun primaryNight(
        verified: Boolean = false,
        quality: Int? = null,
        nap: Boolean = false,
        date: String = today
    ) = SleepNightEntity(
        id = 1L,
        nightDate = date,
        bedTs = bedTs,
        wakeTs = wakeTs,
        source = "auto",
        confidence = 0.85f,
        verified = verified,
        awakenings = 1,
        nap = nap,
        engineVersion = 1,
        quality = quality
    )

    @Test
    fun notifiesAutomaticallyAfterWakeupWhenUnverifiedAndUnnotified() {
        val afterWake = wakeTs + 10 * 60_000L
        assertTrue(
            SleepWakeupGate.shouldNotifyWakeup(
                sleepEnabled = true,
                wakeupReminderEnabled = true,
                todayDate = today,
                night = primaryNight(),
                lastNotifiedDate = null,
                nowUtcMs = afterWake,
                localHour = 7,
                cutoffHour = 0
            )
        )
    }

    @Test
    fun blocksDuplicateNotificationOnSameDay() {
        val afterWake = wakeTs + 10 * 60_000L
        assertFalse(
            SleepWakeupGate.shouldNotifyWakeup(
                sleepEnabled = true,
                wakeupReminderEnabled = true,
                todayDate = today,
                night = primaryNight(),
                lastNotifiedDate = today,
                nowUtcMs = afterWake,
                localHour = 7,
                cutoffHour = 0
            )
        )
    }

    @Test
    fun blocksNotificationBeforeWakeTsOrInDeadOfNight() {
        assertFalse(
            SleepWakeupGate.shouldNotifyWakeup(
                sleepEnabled = true,
                wakeupReminderEnabled = true,
                todayDate = today,
                night = primaryNight(),
                lastNotifiedDate = null,
                nowUtcMs = wakeTs - 60_000L,
                localHour = 6,
                cutoffHour = 0
            )
        )
        assertFalse(
            SleepWakeupGate.shouldNotifyWakeup(
                sleepEnabled = true,
                wakeupReminderEnabled = true,
                todayDate = today,
                night = primaryNight(),
                lastNotifiedDate = null,
                nowUtcMs = wakeTs + 60_000L,
                localHour = 3,
                cutoffHour = 0
            )
        )
    }

    @Test
    fun blocksNotificationOnceVerifiedWithQualityOrDisabled() {
        val afterWake = wakeTs + 10 * 60_000L
        assertFalse(
            SleepWakeupGate.shouldNotifyWakeup(
                sleepEnabled = true,
                wakeupReminderEnabled = true,
                todayDate = today,
                night = primaryNight(verified = true, quality = 4),
                lastNotifiedDate = null,
                nowUtcMs = afterWake,
                localHour = 8,
                cutoffHour = 0
            )
        )
        assertFalse(
            SleepWakeupGate.shouldNotifyWakeup(
                sleepEnabled = true,
                wakeupReminderEnabled = false,
                todayDate = today,
                night = primaryNight(),
                lastNotifiedDate = null,
                nowUtcMs = afterWake,
                localHour = 8,
                cutoffHour = 0
            )
        )
    }

    @Test
    fun computeMorningCandidateOnlyRunsInMorningWindowOncePerDay() {
        assertTrue(
            SleepWakeupGate.shouldComputeMorningCandidate(
                sleepEnabled = true,
                wakeupReminderEnabled = true,
                lastNotifiedDate = "2026-12-12",
                todayDate = today,
                localHour = 7
            )
        )
        assertFalse(
            SleepWakeupGate.shouldComputeMorningCandidate(
                sleepEnabled = true,
                wakeupReminderEnabled = true,
                lastNotifiedDate = today,
                todayDate = today,
                localHour = 7
            )
        )
        assertFalse(
            SleepWakeupGate.shouldComputeMorningCandidate(
                sleepEnabled = true,
                wakeupReminderEnabled = true,
                lastNotifiedDate = null,
                todayDate = today,
                localHour = 2
            )
        )
    }
}
