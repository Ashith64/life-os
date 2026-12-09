package app.lifeos.collectors.notifications

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Privacy-safe notification count payload. Stores only the source package name,
 * aggregated count, and aggregation window duration — never titles, text, or extras.
 */
@Serializable
data class NotifCountPayload(
    @SerialName("package_name")
    val packageName: String,
    @SerialName("count")
    val count: Int,
    @SerialName("window_ms")
    val windowMs: Long
)
