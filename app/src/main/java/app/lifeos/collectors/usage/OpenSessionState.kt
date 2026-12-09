package app.lifeos.collectors.usage

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Persisted across periodic collector runs so foreground app sessions spanning
 * a watermark boundary or logical day cutoff are never lost.
 */
@Serializable
data class OpenSessionState(
    @SerialName("open_app_package")
    val openAppPackage: String? = null,
    @SerialName("open_app_start_ts")
    val openAppStartTs: Long? = null,
    @SerialName("active_app_classes")
    val activeAppClasses: Set<String> = emptySet(),
    @SerialName("is_screen_interactive")
    val isScreenInteractive: Boolean = false,
    @SerialName("is_powered_off")
    val isPoweredOff: Boolean = false,
    @SerialName("last_processed_ts")
    val lastProcessedTs: Long = 0L
)
