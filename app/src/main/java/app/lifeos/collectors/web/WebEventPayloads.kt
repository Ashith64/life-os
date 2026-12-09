package app.lifeos.collectors.web

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class WebVisitPayload(
    @SerialName("browser_package")
    val browserPackage: String,
    @SerialName("domain")
    val domain: String? = null,
    @SerialName("status")
    val status: String
) {
    companion object {
        const val STATUS_OK = "ok"
        const val STATUS_URL_UNAVAILABLE = "url_unavailable"
    }
}
