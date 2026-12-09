package app.lifeos.collectors.steps

import org.junit.Assert.assertEquals
import org.junit.Test

class StepsDeltaCalculatorTest {

    @Test
    fun initialReading_setsBaselineWithZeroDelta() {
        val result = StepsDeltaCalculator.computeDelta(
            currentCounter = 12_345L,
            lastBaseline = null
        )
        assertEquals(0, result.deltaSteps)
        assertEquals(12_345L, result.nextBaseline)
    }

    @Test
    fun monotonicIncrease_returnsExactDeltaAndUpdatesBaseline() {
        val result = StepsDeltaCalculator.computeDelta(
            currentCounter = 12_890L,
            lastBaseline = 12_345L
        )
        assertEquals(545, result.deltaSteps)
        assertEquals(12_890L, result.nextBaseline)

        val noChange = StepsDeltaCalculator.computeDelta(
            currentCounter = 12_890L,
            lastBaseline = 12_890L
        )
        assertEquals(0, noChange.deltaSteps)
        assertEquals(12_890L, noChange.nextBaseline)
    }

    @Test
    fun counterResetAfterReboot_countsFromZeroAndResetsBaseline() {
        val result = StepsDeltaCalculator.computeDelta(
            currentCounter = 320L,
            lastBaseline = 15_400L
        )
        assertEquals(320, result.deltaSteps)
        assertEquals(320L, result.nextBaseline)
    }

    @Test
    fun negativeHardwareGlitch_clampsSafelyToZero() {
        val result = StepsDeltaCalculator.computeDelta(
            currentCounter = -5L,
            lastBaseline = 100L
        )
        assertEquals(0, result.deltaSteps)
        assertEquals(0L, result.nextBaseline)
    }
}
