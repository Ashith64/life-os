package app.lifeos.spikef.domain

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
    fun unlockSucceeded_transitionsToUnlockedAndClearsBackgroundTimestamp() {
        val initial = LockState(isLocked = true, backgroundedAtMs = 1_000L)

        val unlocked = LockPolicy.onUnlockSucceeded(initial)

        assertFalse(unlocked.isLocked)
        assertNull(unlocked.backgroundedAtMs)
        assertEquals(LockTimeoutMode.SIXTY_SECONDS, unlocked.timeoutMode)
    }

    @Test
    fun configChange_doesNotRecordBackgroundOrLockOnReturn() {
        val unlocked = LockPolicy.onUnlockSucceeded(LockState())

        val duringRotation = LockPolicy.onBackgrounded(
            state = unlocked,
            isChangingConfigurations = true,
            nowMs = 10_000L
        )
        assertNull(duringRotation.backgroundedAtMs)
        assertFalse(duringRotation.isLocked)

        val afterRotation = LockPolicy.onForegrounded(
            state = duringRotation,
            nowMs = 500_000L
        )
        assertFalse(afterRotation.state.isLocked)
        assertFalse(afterRotation.didRelock)
        assertNull(afterRotation.elapsedBackgroundMs)
    }

    @Test
    fun backgroundBelowTimeout_staysUnlockedForSixtySecondsAndFiveSeconds() {
        val unlocked60 = LockPolicy.onUnlockSucceeded(LockState())
        val bg60 = LockPolicy.onBackgrounded(unlocked60, isChangingConfigurations = false, nowMs = 10_000L)
        val fg60 = LockPolicy.onForegrounded(bg60, nowMs = 69_999L)

        assertFalse(fg60.state.isLocked)
        assertFalse(fg60.didRelock)
        assertEquals(59_999L, fg60.elapsedBackgroundMs)
        assertNull(fg60.state.backgroundedAtMs)

        val unlocked5 = LockPolicy.onTimeoutModeChanged(unlocked60, LockTimeoutMode.FIVE_SECONDS)
        val bg5 = LockPolicy.onBackgrounded(unlocked5, isChangingConfigurations = false, nowMs = 20_000L)
        val fg5 = LockPolicy.onForegrounded(bg5, nowMs = 24_999L)

        assertFalse(fg5.state.isLocked)
        assertFalse(fg5.didRelock)
        assertEquals(4_999L, fg5.elapsedBackgroundMs)
        assertNull(fg5.state.backgroundedAtMs)
    }

    @Test
    fun backgroundAtOrAboveTimeout_relocksForSixtySecondsAndFiveSeconds() {
        val unlocked60 = LockPolicy.onUnlockSucceeded(LockState())
        val bg60 = LockPolicy.onBackgrounded(unlocked60, isChangingConfigurations = false, nowMs = 10_000L)
        val fg60 = LockPolicy.onForegrounded(bg60, nowMs = 70_000L)

        assertTrue(fg60.state.isLocked)
        assertTrue(fg60.didRelock)
        assertEquals(60_000L, fg60.elapsedBackgroundMs)
        assertNull(fg60.state.backgroundedAtMs)

        val unlocked5 = LockPolicy.onTimeoutModeChanged(unlocked60, LockTimeoutMode.FIVE_SECONDS)
        val bg5 = LockPolicy.onBackgrounded(unlocked5, isChangingConfigurations = false, nowMs = 100_000L)
        val fg5 = LockPolicy.onForegrounded(bg5, nowMs = 107_500L)

        assertTrue(fg5.state.isLocked)
        assertTrue(fg5.didRelock)
        assertEquals(7_500L, fg5.elapsedBackgroundMs)
        assertNull(fg5.state.backgroundedAtMs)
    }

    @Test
    fun offMode_neverAutoLocksOnBackground() {
        val unlockedOff = LockPolicy.onTimeoutModeChanged(
            state = LockPolicy.onUnlockSucceeded(LockState()),
            mode = LockTimeoutMode.OFF
        )

        val bg = LockPolicy.onBackgrounded(unlockedOff, isChangingConfigurations = false, nowMs = 5_000L)
        val fg = LockPolicy.onForegrounded(bg, nowMs = 5_000L + 600_000L)

        assertFalse(fg.state.isLocked)
        assertFalse(fg.didRelock)
        assertEquals(600_000L, fg.elapsedBackgroundMs)
        assertNull(fg.state.backgroundedAtMs)
    }

    @Test
    fun manualLock_locksImmediatelyEvenInOffMode() {
        val unlockedOff = LockPolicy.onTimeoutModeChanged(
            state = LockPolicy.onUnlockSucceeded(LockState()),
            mode = LockTimeoutMode.OFF
        ).copy(backgroundedAtMs = 12_345L)

        val locked = LockPolicy.onManualLock(unlockedOff)

        assertTrue(locked.isLocked)
        assertEquals(LockTimeoutMode.OFF, locked.timeoutMode)
        assertNull(locked.backgroundedAtMs)
    }

    @Test
    fun foregroundedWithoutPriorBackground_isNoOp() {
        val unlocked = LockPolicy.onUnlockSucceeded(LockState())

        val result = LockPolicy.onForegrounded(unlocked, nowMs = 99_000L)

        assertEquals(unlocked, result.state)
        assertFalse(result.didRelock)
        assertNull(result.elapsedBackgroundMs)
    }

    @Test
    fun nonMonotonicClock_clampsElapsedToZeroWithoutRelocking() {
        val unlocked = LockPolicy.onUnlockSucceeded(LockState())
        val bg = LockPolicy.onBackgrounded(unlocked, isChangingConfigurations = false, nowMs = 50_000L)

        val result = LockPolicy.onForegrounded(bg, nowMs = 45_000L)

        assertFalse(result.state.isLocked)
        assertFalse(result.didRelock)
        assertEquals(0L, result.elapsedBackgroundMs)
        assertNull(result.state.backgroundedAtMs)
    }

    @Test
    fun backgroundingWhileAlreadyLocked_staysLockedWithoutReportingRelock() {
        val locked = LockState(isLocked = true, timeoutMode = LockTimeoutMode.FIVE_SECONDS)

        val bg = LockPolicy.onBackgrounded(locked, isChangingConfigurations = false, nowMs = 1_000L)
        assertTrue(bg.isLocked)
        assertNull(bg.backgroundedAtMs)

        val fg = LockPolicy.onForegrounded(bg, nowMs = 20_000L)
        assertTrue(fg.state.isLocked)
        assertFalse(fg.didRelock)
        assertNull(fg.elapsedBackgroundMs)
    }
}
