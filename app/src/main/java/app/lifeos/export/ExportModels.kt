package app.lifeos.export

import app.lifeos.core.model.EventEnvelope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class ExportFormat(
    val label: String,
    val mimeType: String,
    val fileExtension: String
) {
    FULL_ZIP(
        label = "Full Archive (ZIP)",
        mimeType = "application/zip",
        fileExtension = "zip"
    ),
    JSONL_EVENTS(
        label = "Raw Events (JSONL)",
        mimeType = "application/x-ndjson",
        fileExtension = "jsonl"
    ),
    CSV_BUNDLE(
        label = "Tables Only (CSV ZIP)",
        mimeType = "application/zip",
        fileExtension = "zip"
    )
}

data class ExportRequest(
    val format: ExportFormat = ExportFormat.FULL_ZIP,
    val startDate: String? = null,
    val endDate: String? = null,
    val includeMedia: Boolean = true
)

@Serializable
data class ExportManifestEntry(
    @SerialName("path")
    val path: String,
    @SerialName("sha256")
    val sha256: String,
    @SerialName("byte_size")
    val byteSize: Long,
    @SerialName("row_count")
    val rowCount: Long? = null
)

@Serializable
data class ExportManifest(
    @SerialName("schema_version")
    val schemaVersion: Int = EventEnvelope.CURRENT_SCHEMA_VERSION,
    @SerialName("app_version")
    val appVersion: String,
    @SerialName("exported_at_ms")
    val exportedAtMs: Long,
    @SerialName("format")
    val format: String,
    @SerialName("start_date")
    val startDate: String? = null,
    @SerialName("end_date")
    val endDate: String? = null,
    @SerialName("include_media")
    val includeMedia: Boolean = true,
    @SerialName("files")
    val files: List<ExportManifestEntry>
)

data class ExportProgress(
    val stage: String,
    val completedSteps: Int,
    val totalSteps: Int
)

data class ExportResult(
    val format: ExportFormat,
    val manifest: ExportManifest,
    val totalFiles: Int,
    val totalBytesWritten: Long,
    val totalRowsExported: Long,
    val durationMs: Long
)
