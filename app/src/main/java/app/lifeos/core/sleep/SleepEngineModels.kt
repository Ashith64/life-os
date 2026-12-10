package app.lifeos.core.sleep

import app.lifeos.core.model.EventEnvelope

/**
 * Learned bed and wake offsets (in milliseconds) derived from verified nights.
 *
 * Sign convention:
 * - [bedOffsetMs] = median(confirmedBedTs - estimatedBedTs), applied as `gapStart + bedOffsetMs`.
 * - [wakeOffsetMs] = median(estimatedWakeTs - confirmedWakeTs), applied as `gapEnd - wakeOffsetMs`.
 */
data class SleepCalibrationOffsets(
    val bedOffsetMs: Long = 0L,
    val wakeOffsetMs: Long = 0L,
    val verifiedNightCount: Int = 0
)

/**
 * Raw Sleep API segment event normalized for the pure Kotlin sleep engine.
 * Status values follow Google Play Services SleepSegmentEvent:
 * - 0 = STATUS_SUCCESSFUL
 * - 1 = STATUS_MISSING_DATA
 * - 2 = STATUS_NOT_DETECTED
 */
data class SleepApiSegmentInput(
    val startTs: Long,
    val endTs: Long,
    val status: Int
) {
    companion object {
        const val STATUS_SUCCESSFUL = 0
        const val STATUS_MISSING_DATA = 1
        const val STATUS_NOT_DETECTED = 2
    }
}

/**
 * Raw Sleep API classification sample normalized for confidence reinforcement.
 */
data class SleepApiClassifyInput(
    val tsUtc: Long,
    val confidence: Int,
    val motion: Int,
    val light: Int
)

/**
 * Contiguous interval of phone activity (screen interactive or foreground app session).
 */
data class SleepActivityInterval(
    val startTs: Long,
    val endTs: Long,
    val source: String
)

/**
 * Interval during which the device was powered off (`DEVICE_SHUTDOWN` -> `DEVICE_STARTUP`).
 */
data class SleepPowerInterval(
    val shutdownTs: Long,
    val startupTs: Long?
)

/**
 * Complete input bundle for estimating sleep for a single logical [nightDate].
 */
data class SleepEngineInput(
    val nightDate: String,
    val windowStartTs: Long,
    val windowEndTs: Long,
    val tzOffsetMinAtWindowStart: Int,
    val screenEvents: List<EventEnvelope>,
    val appSessions: List<EventEnvelope>,
    val sleepApiSegments: List<SleepApiSegmentInput> = emptyList(),
    val sleepApiClassifies: List<SleepApiClassifyInput> = emptyList(),
    val calibrationOffsets: SleepCalibrationOffsets = SleepCalibrationOffsets(),
    val zoneId: String = "UTC",
    val nextAlarmTs: Long? = null,
    val overnightCharging: Boolean = false
)

/**
 * Estimated sleep period (either primary night or daytime nap candidate).
 */
data class SleepCandidateResult(
    val nightDate: String,
    val bedTs: Long,
    val wakeTs: Long,
    val estimatedBedTs: Long,
    val estimatedWakeTs: Long,
    val confidence: Float,
    val awakenings: Int,
    val nap: Boolean,
    val engineVersion: Int = SleepEngine.ENGINE_VERSION,
    val usedSleepApi: Boolean = false
)

/**
 * Output of [SleepEngine.estimate] for a logical night.
 */
data class SleepEngineOutput(
    val primaryNight: SleepCandidateResult?,
    val naps: List<SleepCandidateResult> = emptyList(),
    val vetoedByPowerOff: Boolean = false
)

/**
 * Historical night record used by [SleepCalibrationEngine] to learn median bed/wake offsets.
 */
data class VerifiedNightCalibrationSample(
    val estimatedBedTs: Long,
    val estimatedWakeTs: Long,
    val confirmedBedTs: Long,
    val confirmedWakeTs: Long,
    val nap: Boolean,
    val verified: Boolean
)
