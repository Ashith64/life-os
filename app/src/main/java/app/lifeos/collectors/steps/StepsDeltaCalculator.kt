package app.lifeos.collectors.steps

data class StepsDeltaResult(
    val deltaSteps: Int,
    val nextBaseline: Long
)

/**
 * Pure Kotlin reboot-safe delta calculator for Android's cumulative
 * `Sensor.TYPE_STEP_COUNTER` (which resets to 0 on device reboot).
 */
object StepsDeltaCalculator {

    fun computeDelta(
        currentCounter: Long,
        lastBaseline: Long?
    ): StepsDeltaResult {
        val safeCurrent = currentCounter.coerceAtLeast(0L)
        if (lastBaseline == null) {
            return StepsDeltaResult(
                deltaSteps = 0,
                nextBaseline = safeCurrent
            )
        }

        val rawDelta = if (safeCurrent < lastBaseline) {
            // Hardware step counter reset after device reboot.
            safeCurrent
        } else {
            safeCurrent - lastBaseline
        }

        return StepsDeltaResult(
            deltaSteps = rawDelta.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            nextBaseline = safeCurrent
        )
    }
}
