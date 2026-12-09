package app.lifeos.spikeb.domain

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

class SleepLogFormatter(
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {

    private val utcFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)

    private val localDateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ssXXX", Locale.US)

    private val localTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)

    fun formatSegment(
        data: SleepSegmentData,
        handoffMode: ReceiverHandoffMode? = null
    ): String {
        val durationMin = (data.endTimeMillis - data.startTimeMillis).coerceAtLeast(0L) / MILLIS_PER_MINUTE
        val latencyMin = (data.receivedAtUtcMs - data.endTimeMillis) / MILLIS_PER_MINUTE

        return buildString {
            append(formatTimestampPair(data.receivedAtUtcMs))
            append(" | SLEEP_SEGMENT")
            append(" | status=").append(data.status.label)
            append(" | start=").append(formatUtcAndLocalTime(data.startTimeMillis))
            append(" | end=").append(formatUtcAndLocalTime(data.endTimeMillis))
            append(" | duration_min=").append(String.format(Locale.US, "%.1f", durationMin))
            append(" | latency_min=").append(String.format(Locale.US, "%.1f", latencyMin))
            if (handoffMode != null) {
                append(" | handoff=").append(handoffMode.label)
            }
        }
    }

    fun formatClassify(
        data: SleepClassifyData,
        handoffMode: ReceiverHandoffMode? = null
    ): String {
        return buildString {
            append(formatTimestampPair(data.receivedAtUtcMs))
            append(" | SLEEP_CLASSIFY")
            append(" | event_ts=").append(formatUtcAndLocalTime(data.timestampMillis))
            append(" | confidence=").append(data.confidence)
            append(" | motion=").append(data.motion)
            append(" | light=").append(data.light)
            if (handoffMode != null) {
                append(" | handoff=").append(handoffMode.label)
            }
        }
    }

    fun formatLifecycleMarker(
        timestampUtcMs: Long,
        type: LifecycleMarkerType,
        detail: String? = null
    ): String {
        val cleanDetail = detail?.let(::sanitizeSingleLine)?.takeIf { it.isNotEmpty() }
        return buildString {
            append(formatTimestampPair(timestampUtcMs))
            append(" | LIFECYCLE")
            append(" | ").append(type.name)
            if (cleanDetail != null) {
                append(" | ").append(cleanDetail)
            }
        }
    }

    private fun formatTimestampPair(epochMs: Long): String {
        val instant = Instant.ofEpochMilli(epochMs)
        val utc = instant.atOffset(ZoneOffset.UTC).format(utcFormatter)
        val local = instant.atZone(zoneId).format(localDateTimeFormatter)
        return "$utc ($local)"
    }

    private fun formatUtcAndLocalTime(epochMs: Long): String {
        val instant = Instant.ofEpochMilli(epochMs)
        val utc = instant.atOffset(ZoneOffset.UTC).format(utcFormatter)
        val localTime = instant.atZone(zoneId).format(localTimeFormatter)
        return "$utc ($localTime)"
    }

    private fun sanitizeSingleLine(raw: String): String =
        raw.replace('\r', ' ').replace('\n', ' ').trim()

    private companion object {
        const val MILLIS_PER_MINUTE = 60_000.0
    }
}
