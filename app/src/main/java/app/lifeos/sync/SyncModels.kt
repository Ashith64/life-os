package app.lifeos.sync

import java.io.File

/**
 * Snapshot of a local file under `LifeLog/` ready for Drive sync planning.
 *
 * [relativePath] always uses forward slashes relative to `LifeLog/`, e.g.:
 * - `days/2026-12-09/journal.json`
 * - `days/2026-12-09/media/photo_081500.webp`
 * - `_meta/manifest.json`
 */
data class LocalSyncFile(
    val relativePath: String,
    val contentHash: String,
    val sizeBytes: Long,
    val mimeType: String
)

enum class UploadMode {
    MULTIPART,
    RESUMABLE
}

sealed interface SyncAction {
    data class DeleteRemote(
        val driveFileId: String,
        val relativePath: String? = null
    ) : SyncAction

    data class UploadNew(
        val file: LocalSyncFile,
        val mode: UploadMode
    ) : SyncAction

    data class UploadUpdate(
        val file: LocalSyncFile,
        val driveFileId: String,
        val mode: UploadMode
    ) : SyncAction

    data class SkipUnchanged(
        val relativePath: String,
        val driveFileId: String
    ) : SyncAction
}

/**
 * Deterministic plan produced by [SyncPlanner.plan].
 * [orderedActions] places remote deletes before uploads, and day files before `_meta/` files.
 */
data class SyncPlan(
    val deletes: List<SyncAction.DeleteRemote>,
    val uploads: List<SyncAction>,
    val skipped: List<SyncAction.SkipUnchanged>
) {
    val orderedActions: List<SyncAction>
        get() = deletes + uploads

    val hasPendingWork: Boolean
        get() = deletes.isNotEmpty() || uploads.isNotEmpty()
}

data class DriveQuotaInfo(
    val usageBytes: Long,
    val limitBytes: Long
) {
    val usageFraction: Float
        get() = if (limitBytes > 0L) {
            (usageBytes.toDouble() / limitBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
}

data class DriveSyncSummary(
    val uploadedCount: Int = 0,
    val deletedCount: Int = 0,
    val skippedCount: Int = 0,
    val failedCount: Int = 0,
    val completedAtUtc: Long = 0L,
    val quota: DriveQuotaInfo? = null,
    val lastError: String? = null
) {
    val isSuccess: Boolean
        get() = failedCount == 0 && lastError == null
}

data class DriveRemoteFile(
    val driveFileId: String,
    val name: String,
    val relativePath: String,
    val mimeType: String,
    val sizeBytes: Long = 0L,
    val md5Checksum: String? = null
)

/**
 * Result of a remote delete call.
 * Both HTTP 204 (deleted) and HTTP 404 (already absent) clear `pending_drive_deletes`.
 */
enum class RemoteDeleteResult {
    DELETED,
    ALREADY_NOT_FOUND
}

/**
 * Abstraction over the Google Drive REST v3 API so sync and restore logic can be unit-tested
 * with fakes without network calls or Android dependencies.
 */
interface DriveRemoteClient {

    /**
     * Finds or creates the single root `LifeLog` folder and returns its Drive file ID.
     */
    suspend fun ensureRootFolder(folderName: String = ROOT_FOLDER_NAME): String

    /**
     * Finds or creates nested folders under [rootFolderId] for [relativeDir]
     * (e.g., `days/2026-12-09/media` or `_meta`) and returns the leaf folder's Drive ID.
     */
    suspend fun ensureFolderHierarchy(rootFolderId: String, relativeDir: String): String

    /**
     * Uploads a new file or updates an existing [existingDriveFileId] using multipart upload.
     * Returns the Drive file ID.
     */
    suspend fun uploadMultipart(
        parentFolderId: String,
        fileName: String,
        mimeType: String,
        localFile: File,
        existingDriveFileId: String? = null
    ): String

    /**
     * Uploads a new file or updates an existing [existingDriveFileId] using chunked resumable upload.
     * Returns the Drive file ID.
     */
    suspend fun uploadResumable(
        parentFolderId: String,
        fileName: String,
        mimeType: String,
        localFile: File,
        existingDriveFileId: String? = null
    ): String

    /**
     * Deletes [driveFileId] on Drive. Treats HTTP 204 and HTTP 404 as cleared.
     */
    suspend fun deleteFile(driveFileId: String): RemoteDeleteResult

    /**
     * Reads the account's Drive storage quota (`about.get?fields=storageQuota(usage,limit)`).
     */
    suspend fun getStorageQuota(): DriveQuotaInfo

    /**
     * Lists all non-folder files recursively under [rootFolderId] with paths relative to `LifeLog/`.
     */
    suspend fun listFilesRecursive(rootFolderId: String): List<DriveRemoteFile>

    /**
     * Downloads [driveFileId] directly into [targetFile].
     */
    suspend fun downloadFile(driveFileId: String, targetFile: File)

    companion object {
        const val ROOT_FOLDER_NAME = "LifeLog"
    }
}
