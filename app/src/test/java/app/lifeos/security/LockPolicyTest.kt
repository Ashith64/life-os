package app.lifeos.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockPolicyTest {

    @Test
    fun coldStart_isLockedWithSixtySecondsTimeout() {
        val state = LockState()

        assertTrue(state.isLocked)
        assertEquals(LockTimeoutMode.SIXTY_SECONDS, state.timeoutMode)
        assertNull(state.backgroundedAtMs)
    }

    @Test
    fun unlockSucceeded_unlocksAndClearsBackgroundTimestamp() {
        val unlocked = LockPolicy.onUnlockSucceeded(
            LockState(isLocked = true, backgroundedAtMs = 5_000L)
        )

        assertFalse(unlocked.isLocked)
        assertNull(unlocked.backgroundedAtMs)
    }

    @Test
    fun configChange_doesNotRelock() {
        val unlocked = LockPolicy.onUnlockSucceeded(LockState())
        val bg = LockPolicy.onBackgrounded(
            state = unlocked,
            isChangingConfigurations = true,
            nowMs = 10_000L
        )
        val fg = LockPolicy.onForegrounded(bg, nowMs = 200_000L)

        assertFalse(fg.state.isLocked)
        assertFalse(fg.didRelock)
        assertNull(fg.elapsedBackgroundMs)
    }

    @Test
    fun backgroundBelowTimeout_staysUnlocked() {
        val unlocked = LockPolicy.onUnlockSucceeded(LockState())
        val bg = LockPolicy.onBackgrounded(unlocked, isChangingConfigurations = false, nowMs = 10_000L)
        val fg = LockPolicy.onForegrounded(bg, nowMs = 69_999L)

        assertFalse(fg.state.isLocked)
        assertFalse(fg.didRelock)
        assertEquals(59_999L, fg.elapsedBackgroundMs)
    }

    @Test
    fun backgroundAtOrAboveTimeout_relocks() {
        val unlocked = LockPolicy.onUnlockSucceeded(LockState())
        val bg = LockPolicy.onBackgrounded(unlocked, isChangingConfigurations = false, nowMs = 10_000L)
        val fg = LockPolicy.onForegrounded(bg, nowMs = 70_000L)

        assertTrue(fg.state.isLocked)
        assertTrue(fg.didRelock)
        assertEquals(60_000L, fg.elapsedBackgroundMs)
    }

    @Test
    fun offMode_neverAutoLocksOnBackground() {
        val unlockedOff = LockPolicy.onTimeoutModeChanged(
            state = LockPolicy.onUnlockSucceeded(LockState()),
            mode = LockTimeoutMode.OFF
        )
        val bg = LockPolicy.onBackgrounded(unlockedOff, isChangingConfigurations = false, nowMs = 1_000L)
        val fg = LockPolicy.onForegrounded(bg, nowMs = 601_000L)

        assertFalse(fg.state.isLocked)
        assertFalse(fg.didRelock)
        assertEquals(600_000L, fg.elapsedBackgroundMs)
    }

    @Test
    fun manualLock_locksImmediatelyEvenInOffMode() {
        val unlockedOff = LockPolicy.onTimeoutModeChanged(
            state = LockPolicy.onUnlockSucceeded(LockState()),
            mode = LockTimeoutMode.OFF
        )

        val locked = LockPolicy.onManualLock(unlockedOff)

        assertTrue(locked.isLocked)
        assertNull(locked.backgroundedAtMs)
    }

    @Test
    fun nonMonotonicClock_clampsElapsedToZero() {
        val unlocked = LockPolicy.onUnlockSucceeded(LockState())
        val bg = LockPolicy.onBackgrounded(unlocked, isChangingConfigurations = false, nowMs = 50_000L)
        val fg = LockPolicy.onForegrounded(bg, nowMs = 40_000L)

        assertFalse(fg.state.isLocked)
        assertFalse(fg.didRelock)
        assertEquals(0L, fg.elapsedBackgroundMs)
    }
}
