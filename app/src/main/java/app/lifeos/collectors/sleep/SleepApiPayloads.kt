package app.lifeos.collectors.sleep

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SleepSegmentPayload(
    @SerialName("start_ts")
    val startTs: Long,
    @SerialName("end_ts")
    val endTs: Long,
    @SerialName("duration_ms")
    val durationMs: Long,
    @SerialName("status")
    val status: Int
)

@Serializable
data class SleepClassifyPayload(
    @SerialName("ts_utc")
    val tsUtc: Long,
    @SerialName("confidence")
    val confidence: Int,
    @SerialName("motion")
    val motion: Int,
    @SerialName("light")
    val light: Int
)

@Serializable
data class SleepIngestionBatch(
    @SerialName("segments")
    val segments: List<SleepSegmentPayload> = emptyList(),
    @SerialName("classifies")
    val classifies: List<SleepClassifyPayload> = emptyList()
) {
    val isEmpty: Boolean
        get() = segments.isEmpty() && classifies.isEmpty()
}
