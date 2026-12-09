package app.lifeos.spikeb.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class SleepLogFormatterTest {

    private lateinit var formatter: SleepLogFormatter

    // Fixed IST (+05:30) zone so tests are deterministic regardless of host timezone.
    private val istZone = ZoneOffset.ofHoursMinutes(5, 30)

    @Before
    fun setUp() {
        formatter = SleepLogFormatter(zoneId = istZone)
    }

    @Test
    fun formatSegment_successful_includesUtcLocalDurationStatusLatencyAndHandoff() {
        val startMs = Instant.parse("2026-12-08T17:30:00Z").toEpochMilli() // 23:00:00 IST
        val endMs = Instant.parse("2026-12-09T01:30:00Z").toEpochMilli()   // 07:00:00 IST
        val receivedMs = Instant.parse("2026-12-09T03:00:00Z").toEpochMilli() // 08:30:00 IST (+90 min latency)

        val line = formatter.formatSegment(
            data = SleepSegmentData(
                startTimeMillis = startMs,
                endTimeMillis = endMs,
                status = SleepSegmentStatus.SUCCESSFUL,
                receivedAtUtcMs = receivedMs
            ),
            handoffMode = ReceiverHandoffMode.GO_ASYNC
        )

        assertTrue(line.startsWith("2026-12-09T03:00:00Z (2026-12-09 08:30:00+05:30) | SLEEP_SEGMENT"))
        assertTrue(line.contains("status=SUCCESSFUL"))
        assertTrue(line.contains("start=2026-12-08T17:30:00Z (23:00:00)"))
        assertTrue(line.contains("end=2026-12-09T01:30:00Z (07:00:00)"))
        assertTrue(line.contains("duration_min=480.0"))
        assertTrue(line.contains("latency_min=90.0"))
        assertTrue(line.contains("handoff=goAsync"))
    }

    @Test
    fun formatSegment_missingDataAndNotDetectedAndNegativeLatency() {
        val startMs = Instant.parse("2026-12-09T00:00:00Z").toEpochMilli()
        val endMs = Instant.parse("2026-12-09T01:00:00Z").toEpochMilli()
        val receivedEarlierMs = Instant.parse("2026-12-09T00:55:00Z").toEpochMilli()

        val missingLine = formatter.formatSegment(
            SleepSegmentData(startMs, endMs, SleepSegmentStatus.MISSING_DATA, receivedEarlierMs)
        )
        assertTrue(missingLine.contains("status=MISSING_DATA"))
        assertTrue(missingLine.contains("duration_min=60.0"))
        assertTrue(missingLine.contains("latency_min=-5.0"))
        assertFalse(missingLine.contains("handoff="))

        val notDetectedLine = formatter.formatSegment(
            SleepSegmentData(endMs, startMs, SleepSegmentStatus.NOT_DETECTED, startMs)
        )
        assertTrue(notDetectedLine.contains("status=NOT_DETECTED"))
        assertTrue(notDetectedLine.contains("duration_min=0.0"))
        assertTrue(notDetectedLine.contains("latency_min=0.0"))
    }

    @Test
    fun formatClassify_includesTimestampsConfidenceMotionLightAndHandoff() {
        val eventMs = Instant.parse("2026-12-09T02:59:30Z").toEpochMilli() // 08:29:30 IST
        val receivedMs = Instant.parse("2026-12-09T03:00:00Z").toEpochMilli() // 08:30:00 IST

        val line = formatter.formatClassify(
            data = SleepClassifyData(
                timestampMillis = eventMs,
                confidence = 87,
                motion = 2,
                light = 1,
                receivedAtUtcMs = receivedMs
            ),
            handoffMode = ReceiverHandoffMode.WORK_MANAGER
        )

        assertEquals(
            "2026-12-09T03:00:00Z (2026-12-09 08:30:00+05:30) | SLEEP_CLASSIFY | " +
                "event_ts=2026-12-09T02:59:30Z (08:29:30) | confidence=87 | motion=2 | light=1 | handoff=WorkManager",
            line
        )
    }

    @Test
    fun formatLifecycleMarker_withAndWithoutDetailAndSanitizesNewlines() {
        val tsMs = Instant.parse("2026-12-09T04:00:00Z").toEpochMilli() // 09:30:00 IST

        val withoutDetail = formatter.formatLifecycleMarker(
            timestampUtcMs = tsMs,
            type = LifecycleMarkerType.BOOT_COMPLETED
        )
        assertEquals(
            "2026-12-09T04:00:00Z (2026-12-09 09:30:00+05:30) | LIFECYCLE | BOOT_COMPLETED",
            withoutDetail
        )

        val withDetail = formatter.formatLifecycleMarker(
            timestampUtcMs = tsMs,
            type = LifecycleMarkerType.EMPTY_INTENT_RECEIVED,
            detail = "flag=FLAG_IMMUTABLE\naction=ACTION_SLEEP_EVENTS\r"
        )
        assertFalse(withDetail.contains("\n"))
        assertFalse(withDetail.contains("\r"))
        assertEquals(
            "2026-12-09T04:00:00Z (2026-12-09 09:30:00+05:30) | LIFECYCLE | EMPTY_INTENT_RECEIVED | " +
                "flag=FLAG_IMMUTABLE action=ACTION_SLEEP_EVENTS",
            withDetail
        )
    }
}
