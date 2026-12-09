package app.lifeos.core.sleep

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class SleepCalibrationEngineTest {

    private val minMs = 60_000L

    @Test
    fun returnsZeroOffsetsWhenFewerThanFiveVerifiedNights() {
        val emptyOffsets = SleepCalibrationEngine.computeOffsets(emptyList())
        assertEquals(0L, emptyOffsets.bedOffsetMs)
        assertEquals(0L, emptyOffsets.wakeOffsetMs)
        assertEquals(0, emptyOffsets.verifiedNightCount)

        val fourSamples = (1..4).map { idx ->
            sample(
                estBedIso = "2026-12-0${idx}T23:00:00Z",
                confBedIso = "2026-12-0${idx}T23:20:00Z",
                estWakeIso = "2026-12-0${idx + 1}T07:15:00Z",
                confWakeIso = "2026-12-0${idx + 1}T07:00:00Z",
                verified = true,
                nap = false
            )
        }

        val partialOffsets = SleepCalibrationEngine.computeOffsets(fourSamples)
        assertEquals(0L, partialOffsets.bedOffsetMs)
        assertEquals(0L, partialOffsets.wakeOffsetMs)
        assertEquals(4, partialOffsets.verifiedNightCount)
    }

    @Test
    fun computesMedianOffsetsForOddAndEvenVerifiedNightCounts() {
        val bedDeltasMin = listOf(5L, 40L, 15L, 10L, 25L)
        val wakeDeltasMin = listOf(30L, 2L, 12L, 18L, 8L)

        val fiveSamples = bedDeltasMin.indices.map { i ->
            val estBed = Instant.parse("2026-12-0${i + 1}T23:00:00Z").toEpochMilli()
            val estWake = Instant.parse("2026-12-0${i + 2}T07:30:00Z").toEpochMilli()
            VerifiedNightCalibrationSample(
                estimatedBedTs = estBed,
                estimatedWakeTs = estWake,
                confirmedBedTs = estBed + bedDeltasMin[i] * minMs,
                confirmedWakeTs = estWake - wakeDeltasMin[i] * minMs,
                nap = false,
                verified = true
            )
        }

        val oddResult = SleepCalibrationEngine.computeOffsets(fiveSamples)
        assertEquals(15 * minMs, oddResult.bedOffsetMs)
        assertEquals(12 * minMs, oddResult.wakeOffsetMs)
        assertEquals(5, oddResult.verifiedNightCount)

        val sixthSample = VerifiedNightCalibrationSample(
            estimatedBedTs = Instant.parse("2026-12-06T23:00:00Z").toEpochMilli(),
            estimatedWakeTs = Instant.parse("2026-12-07T07:30:00Z").toEpochMilli(),
            confirmedBedTs = Instant.parse("2026-12-06T23:00:00Z").toEpochMilli() + 21 * minMs,
            confirmedWakeTs = Instant.parse("2026-12-07T07:30:00Z").toEpochMilli() - 16 * minMs,
            nap = false,
            verified = true
        )

        val evenResult = SleepCalibrationEngine.computeOffsets(fiveSamples + sixthSample)
        assertEquals(18 * minMs, evenResult.bedOffsetMs)
        assertEquals(14 * minMs, evenResult.wakeOffsetMs)
        assertEquals(6, evenResult.verifiedNightCount)
    }

    @Test
    fun clipsOffsetsToPlusOrMinusFortyFiveMinutes() {
        val largePositiveSamples = (1..5).map { idx ->
            val estBed = Instant.parse("2026-12-0${idx}T22:00:00Z").toEpochMilli()
            val estWake = Instant.parse("2026-12-0${idx + 1}T08:00:00Z").toEpochMilli()
            VerifiedNightCalibrationSample(
                estimatedBedTs = estBed,
                estimatedWakeTs = estWake,
                confirmedBedTs = estBed + 90 * minMs,
                confirmedWakeTs = estWake + 75 * minMs,
                nap = false,
                verified = true
            )
        }

        val clipped = SleepCalibrationEngine.computeOffsets(largePositiveSamples)
        assertEquals(45 * minMs, clipped.bedOffsetMs)
        assertEquals(-45 * minMs, clipped.wakeOffsetMs)
    }

    @Test
    fun ignoresUnverifiedAndNapSamples() {
        val validSamples = (1..5).map { idx ->
            val estBed = Instant.parse("2026-12-0${idx}T23:00:00Z").toEpochMilli()
            val estWake = Instant.parse("2026-12-0${idx + 1}T07:00:00Z").toEpochMilli()
            VerifiedNightCalibrationSample(
                estimatedBedTs = estBed,
                estimatedWakeTs = estWake,
                confirmedBedTs = estBed + 10 * minMs,
                confirmedWakeTs = estWake - 5 * minMs,
                nap = false,
                verified = true
            )
        }

        val unverifiedNoise = (1..5).map { idx ->
            val estBed = Instant.parse("2026-12-1${idx}T23:00:00Z").toEpochMilli()
            val estWake = Instant.parse("2026-12-1${idx + 1}T07:00:00Z").toEpochMilli()
            VerifiedNightCalibrationSample(
                estimatedBedTs = estBed,
                estimatedWakeTs = estWake,
                confirmedBedTs = estBed + 45 * minMs,
                confirmedWakeTs = estWake - 45 * minMs,
                nap = false,
                verified = false
            )
        }

        val verifiedNapNoise = (1..5).map { idx ->
            val estBed = Instant.parse("2026-12-2${idx}T14:00:00Z").toEpochMilli()
            val estWake = Instant.parse("2026-12-2${idx}T15:00:00Z").toEpochMilli()
            VerifiedNightCalibrationSample(
                estimatedBedTs = estBed,
                estimatedWakeTs = estWake,
                confirmedBedTs = estBed + 30 * minMs,
                confirmedWakeTs = estWake - 30 * minMs,
                nap = true,
                verified = true
            )
        }

        val offsets = SleepCalibrationEngine.computeOffsets(
            validSamples + unverifiedNoise + verifiedNapNoise
        )
        assertEquals(10 * minMs, offsets.bedOffsetMs)
        assertEquals(5 * minMs, offsets.wakeOffsetMs)
        assertEquals(5, offsets.verifiedNightCount)
    }

    @Test
    fun handlesMidnightCrossingBetweenEstimatedAndConfirmedBedTimes() {
        val samples = (1..5).map { idx ->
            val estBed = Instant.parse("2026-12-0${idx}T23:45:00Z").toEpochMilli()
            val confBed = Instant.parse("2026-12-0${idx + 1}T00:10:00Z").toEpochMilli()
            val estWake = Instant.parse("2026-12-0${idx + 1}T07:10:00Z").toEpochMilli()
            val confWake = Instant.parse("2026-12-0${idx + 1}T06:55:00Z").toEpochMilli()
            VerifiedNightCalibrationSample(
                estimatedBedTs = estBed,
                estimatedWakeTs = estWake,
                confirmedBedTs = confBed,
                confirmedWakeTs = confWake,
                nap = false,
                verified = true
            )
        }

        val offsets = SleepCalibrationEngine.computeOffsets(samples)
        assertEquals(25 * minMs, offsets.bedOffsetMs)
        assertEquals(15 * minMs, offsets.wakeOffsetMs)
    }

    private fun sample(
        estBedIso: String,
        confBedIso: String,
        estWakeIso: String,
        confWakeIso: String,
        verified: Boolean,
        nap: Boolean
    ) = VerifiedNightCalibrationSample(
        estimatedBedTs = Instant.parse(estBedIso).toEpochMilli(),
        estimatedWakeTs = Instant.parse(estWakeIso).toEpochMilli(),
        confirmedBedTs = Instant.parse(confBedIso).toEpochMilli(),
        confirmedWakeTs = Instant.parse(confWakeIso).toEpochMilli(),
        nap = nap,
        verified = verified
    )
}
