package app.lifeos.sync

import android.content.Context
import app.lifeos.BuildConfig
import app.lifeos.core.db.dao.SyncDao
import app.lifeos.core.db.entity.SyncStateEntity
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.time.DayCutoff
import app.lifeos.security.EncryptionMeta
import app.lifeos.security.StorageCipher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrates end-to-end Google Drive backup of the local `LifeLog/` mirror.
 *
 * Flow:
 * 1. Regenerates today's and yesterday's day files from Room via [DayMirrorRegenerator].
 * 2. Scans `days/` files, computes per-file on-disk SHA-256 hashes (streaming, O(1) memory),
 *    and writes deterministic `_meta/` files (`schema_version.txt`, `data_dictionary.md`,
 *    `manifest.json`) through [StorageCipher].
 * 3. Runs [SyncPlanner.plan] against `sync_state` and `pending_drive_deletes`.
 * 4. Executes remote deletes first (clearing rows on HTTP 204/404), then changed uploads
 *    (multipart for small files, resumable for media and files >= 5 MiB).
 * 5. Refreshes Drive storage quota and records sync status in [UserPreferencesRepository].
 *
 * Privacy invariant: never logs personal data, filenames, or access tokens.
 */
@Singleton
class DriveSyncCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dayMirrorRegenerator: DayMirrorRegenerator,
    private val syncDao: SyncDao,
    private val driveClient: DriveRemoteClient,
    private val preferencesRepository: UserPreferencesRepository,
    private val cipher: StorageCipher,
    private val notificationHelper: DriveSyncNotificationHelper
) {

    private val json: Json = EventEnvelope.DefaultJson
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    private val syncMutex = Mutex()

    suspend fun syncNow(): DriveSyncSummary = syncMutex.withLock {
        withContext(ioDispatcher) {
            val nowUtc = System.currentTimeMillis()
            val prefs = preferencesRepository.preferences.first()

            try {
                // 1. Refresh recent logical days in LifeLog/days/ so collector/sleep/task updates are mirrored.
                val tzOffsetMin = ZoneId.systemDefault()
                    .rules
                    .getOffset(Instant.ofEpochMilli(nowUtc))
                    .totalSeconds / 60
                val todayDate = DayCutoff.deriveLocalDate(
                    tsUtcMillis = nowUtc,
                    tzOffsetMin = tzOffsetMin,
                    cutoffHour = prefs.dayCutoffHour
                )
                val yesterdayDate = LocalDate.parse(todayDate).minusDays(1).toString()

                dayMirrorRegenerator.regenerateDay(yesterdayDate)
                dayMirrorRegenerator.regenerateDay(todayDate)

                val lifeLogRoot = File(context.filesDir, DayMirrorRegenerator.ROOT_DIR_NAME)
                if (!lifeLogRoot.exists()) {
                    lifeLogRoot.mkdirs()
                }

                // 2. Scan days/ files and write deterministic _meta/ files through StorageCipher.
                val dayFiles = scanSubtree(
                    rootDir = lifeLogRoot,
                    subDir = File(lifeLogRoot, "days")
                )
                val metaFiles = writeMetaFiles(
                    lifeLogRoot = lifeLogRoot,
                    dayFiles = dayFiles
                )
                val allLocalFiles = dayFiles + metaFiles

                // 3. Build deterministic per-file sync plan.
                val syncStates = syncDao.getAllSyncStates()
                val pendingDeletes = syncDao.getAllPendingDeletes()
                val plan = SyncPlanner.plan(
                    localFiles = allLocalFiles,
                    syncStates = syncStates,
                    pendingDeletes = pendingDeletes
                )

                // 4. Resolve root LifeLog folder on Drive and persist its ID.
                val rootFolderId = driveClient.ensureRootFolder(DriveRemoteClient.ROOT_FOLDER_NAME)
                if (prefs.driveRootFolderId != rootFolderId) {
                    preferencesRepository.setDriveRootFolderId(rootFolderId)
                }

                // 5. Execute deletes first, then changed uploads.
                var uploadedCount = 0
                var deletedCount = 0
                var failedCount = 0
                var lastError: String? = null

                for (action in plan.orderedActions) {
                    when (action) {
                        is SyncAction.DeleteRemote -> {
                            try {
                                driveClient.deleteFile(action.driveFileId)
                                syncDao.removePendingDeleteByDriveFileId(action.driveFileId)
                                action.relativePath?.let { syncDao.deleteSyncStateByPath(it) }
                                deletedCount++
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: DriveResolutionRequiredException) {
                                preferencesRepository.recordDriveSyncError(ERROR_CONSENT_REQUIRED)
                                throw e
                            } catch (e: DriveHttpException) {
                                if (e.statusCode == HTTP_UNAUTHORIZED) {
                                    preferencesRepository.recordDriveSyncError(ERROR_AUTH_EXPIRED)
                                    throw e
                                }
                                failedCount++
                                lastError = sanitizeError(e)
                            } catch (e: Exception) {
                                failedCount++
                                lastError = sanitizeError(e)
                            }
                        }

                        is SyncAction.UploadNew -> {
                            val outcome = executeUpload(
                                rootFolderId = rootFolderId,
                                lifeLogRoot = lifeLogRoot,
                                localSyncFile = action.file,
                                existingDriveFileId = null,
                                mode = action.mode,
                                nowUtc = nowUtc
                            )
                            if (outcome == null) {
                                uploadedCount++
                            } else {
                                failedCount++
                                lastError = outcome
                            }
                        }

                        is SyncAction.UploadUpdate -> {
                            val outcome = executeUpload(
                                rootFolderId = rootFolderId,
                                lifeLogRoot = lifeLogRoot,
                                localSyncFile = action.file,
                                existingDriveFileId = action.driveFileId,
                                mode = action.mode,
                                nowUtc = nowUtc
                            )
                            if (outcome == null) {
                                uploadedCount++
                            } else {
                                failedCount++
                                lastError = outcome
                            }
                        }

                        is SyncAction.SkipUnchanged -> Unit
                    }
                }

                // 6. Refresh Drive storage quota (15 GB meter) without failing an otherwise clean sync.
                val quota = try {
                    driveClient.getStorageQuota().also { info ->
                        preferencesRepository.setDriveQuota(
                            usedBytes = info.usageBytes,
                            limitBytes = info.limitBytes
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DriveResolutionRequiredException) {
                    preferencesRepository.recordDriveSyncError(ERROR_CONSENT_REQUIRED)
                    throw e
                } catch (_: Exception) {
                    null
                }

                val completedAt = System.currentTimeMillis()
                if (failedCount == 0) {
                    preferencesRepository.recordDriveSyncSuccess(completedAt)
                    notificationHelper.cancelBackupFailureNotification()
                } else {
                    preferencesRepository.recordDriveSyncError(
                        lastError ?: "Drive backup completed with $failedCount error(s)."
                    )
                }

                DriveSyncSummary(
                    uploadedCount = uploadedCount,
                    deletedCount = deletedCount,
                    skippedCount = plan.skipped.size,
                    failedCount = failedCount,
                    completedAtUtc = completedAt,
                    quota = quota,
                    lastError = lastError
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: DriveResolutionRequiredException) {
                preferencesRepository.recordDriveSyncError(ERROR_CONSENT_REQUIRED)
                throw e
            } catch (e: Exception) {
                preferencesRepository.recordDriveSyncError(sanitizeError(e))
                throw e
            }
        }
    }

    /**
     * Uploads a single file and updates `sync_state`.
     * Returns `null` on success, or a sanitized error string on recoverable failure.
     * Rethrows [CancellationException], [DriveResolutionRequiredException], and HTTP 401.
     */
    private suspend fun executeUpload(
        rootFolderId: String,
        lifeLogRoot: File,
        localSyncFile: LocalSyncFile,
        existingDriveFileId: String?,
        mode: UploadMode,
        nowUtc: Long
    ): String? {
        val localFile = File(lifeLogRoot, localSyncFile.relativePath)
        if (!localFile.exists() || !localFile.isFile) {
            return null
        }

        val parentDir = localSyncFile.relativePath.substringBeforeLast('/', "")
        val fileName = localSyncFile.relativePath.substringAfterLast('/')

        return try {
            val parentFolderId = driveClient.ensureFolderHierarchy(rootFolderId, parentDir)
            val driveFileId = try {
                performUpload(
                    parentFolderId = parentFolderId,
                    fileName = fileName,
                    mimeType = localSyncFile.mimeType,
                    localFile = localFile,
                    existingDriveFileId = existingDriveFileId,
                    mode = mode
                )
            } catch (e: DriveHttpException) {
                // If an existing remote file was manually removed on Drive, recreate it cleanly.
                if (e.statusCode == HTTP_NOT_FOUND && !existingDriveFileId.isNullOrBlank()) {
                    performUpload(
                        parentFolderId = parentFolderId,
                        fileName = fileName,
                        mimeType = localSyncFile.mimeType,
                        localFile = localFile,
                        existingDriveFileId = null,
                        mode = mode
                    )
                } else {
                    throw e
                }
            }

            syncDao.upsertSyncState(
                SyncStateEntity(
                    relativePath = localSyncFile.relativePath,
                    contentHash = localSyncFile.contentHash,
                    driveFileId = driveFileId,
                    lastSuccessTs = nowUtc,
                    lastError = null
                )
            )
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: DriveResolutionRequiredException) {
            preferencesRepository.recordDriveSyncError(ERROR_CONSENT_REQUIRED)
            throw e
        } catch (e: DriveHttpException) {
            if (e.statusCode == HTTP_UNAUTHORIZED) {
                preferencesRepository.recordDriveSyncError(ERROR_AUTH_EXPIRED)
                throw e
            }
            val message = sanitizeError(e)
            recordFileFailure(localSyncFile, existingDriveFileId, message)
            message
        } catch (e: Exception) {
            val message = sanitizeError(e)
            recordFileFailure(localSyncFile, existingDriveFileId, message)
            message
        }
    }

    private suspend fun performUpload(
        parentFolderId: String,
        fileName: String,
        mimeType: String,
        localFile: File,
        existingDriveFileId: String?,
        mode: UploadMode
    ): String = when (mode) {
        UploadMode.MULTIPART -> driveClient.uploadMultipart(
            parentFolderId = parentFolderId,
            fileName = fileName,
            mimeType = mimeType,
            localFile = localFile,
            existingDriveFileId = existingDriveFileId
        )

        UploadMode.RESUMABLE -> driveClient.uploadResumable(
            parentFolderId = parentFolderId,
            fileName = fileName,
            mimeType = mimeType,
            localFile = localFile,
            existingDriveFileId = existingDriveFileId
        )
    }

    private suspend fun recordFileFailure(
        localSyncFile: LocalSyncFile,
        existingDriveFileId: String?,
        errorMessage: String
    ) {
        val previous = syncDao.getSyncStateByPath(localSyncFile.relativePath)
        syncDao.upsertSyncState(
            SyncStateEntity(
                relativePath = localSyncFile.relativePath,
                contentHash = previous?.contentHash ?: localSyncFile.contentHash,
                driveFileId = existingDriveFileId ?: previous?.driveFileId,
                lastSuccessTs = previous?.lastSuccessTs,
                lastError = errorMessage
            )
        )
    }

    private fun scanSubtree(rootDir: File, subDir: File): List<LocalSyncFile> {
        if (!subDir.exists() || !subDir.isDirectory) {
            return emptyList()
        }
        val rootPath = rootDir.toPath()
        val files = mutableListOf<LocalSyncFile>()

        subDir.walkTopDown()
            .filter { file ->
                file.isFile && !file.name.startsWith(".")
            }
            .forEach { file ->
                val relPath = SyncPlanner.normalizePath(
                    rootPath.relativize(file.toPath()).toString()
                )
                files.add(
                    LocalSyncFile(
                        relativePath = relPath,
                        contentHash = sha256File(file),
                        sizeBytes = file.length(),
                        mimeType = mimeTypeForPath(relPath)
                    )
                )
            }

        return files.sortedBy { it.relativePath }
    }

    private fun writeMetaFiles(
        lifeLogRoot: File,
        dayFiles: List<LocalSyncFile>
    ): List<LocalSyncFile> {
        val metaDir = File(lifeLogRoot, META_DIR_NAME)
        if (!metaDir.exists()) {
            metaDir.mkdirs()
        }

        val sortedDayFiles = dayFiles.sortedBy { it.relativePath }
        val dayDates = sortedDayFiles
            .mapNotNull { extractDayDate(it.relativePath) }
            .distinct()
            .sorted()

        val manifest = BackupManifestDocument(
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = BuildConfig.VERSION_NAME,
            days = dayDates,
            files = sortedDayFiles.map { file ->
                BackupManifestFileEntry(
                    relativePath = file.relativePath,
                    sha256 = file.contentHash,
                    sizeBytes = file.sizeBytes
                )
            }
        )

        val schemaVersionText = "${EventEnvelope.CURRENT_SCHEMA_VERSION}\n"
        val manifestJson = json.encodeToString(manifest)
        val dataDictionaryMd = buildDataDictionaryMarkdown()

        val writtenSchema = writeEncryptedMetaFile(
            lifeLogRoot = lifeLogRoot,
            relativePath = "$META_DIR_NAME/schema_version.txt",
            plainBytes = schemaVersionText.toByteArray(StandardCharsets.UTF_8),
            mimeType = "text/plain"
        )
        val writtenDict = writeEncryptedMetaFile(
            lifeLogRoot = lifeLogRoot,
            relativePath = "$META_DIR_NAME/data_dictionary.md",
            plainBytes = dataDictionaryMd.toByteArray(StandardCharsets.UTF_8),
            mimeType = "text/markdown"
        )
        val writtenManifest = writeEncryptedMetaFile(
            lifeLogRoot = lifeLogRoot,
            relativePath = "$META_DIR_NAME/manifest.json",
            plainBytes = manifestJson.toByteArray(StandardCharsets.UTF_8),
            mimeType = "application/json"
        )

        val metaFiles = mutableListOf(writtenDict, writtenManifest, writtenSchema)

        // Include platform-independent encryption metadata envelopes in _meta/ when present.
        val encryptionMetaFileNames = listOf(
            EncryptionMeta.FILE_ENCRYPTION_META,
            EncryptionMeta.FILE_DEK_KEYSET,
            EncryptionMeta.FILE_MK_PASSPHRASE
        )
        for (fileName in encryptionMetaFileNames) {
            val file = File(metaDir, fileName)
            if (file.exists() && file.isFile) {
                metaFiles.add(
                    LocalSyncFile(
                        relativePath = "$META_DIR_NAME/$fileName",
                        contentHash = sha256File(file),
                        sizeBytes = file.length(),
                        mimeType = "application/json"
                    )
                )
            }
        }

        return metaFiles.sortedBy { it.relativePath }
    }

    private fun writeEncryptedMetaFile(
        lifeLogRoot: File,
        relativePath: String,
        plainBytes: ByteArray,
        mimeType: String
    ): LocalSyncFile {
        val targetFile = File(lifeLogRoot, relativePath)
        val aad = relativePath.toByteArray(StandardCharsets.UTF_8)
        val encryptedBytes = cipher.encrypt(plainBytes, associatedData = aad)
        val hash = sha256Bytes(encryptedBytes)

        val tempFile = File(targetFile.parentFile, ".${targetFile.name}.tmp")
        try {
            tempFile.outputStream().use { out ->
                out.write(encryptedBytes)
                out.flush()
            }
            moveAtomically(tempFile, targetFile)
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }

        return LocalSyncFile(
            relativePath = relativePath,
            contentHash = hash,
            sizeBytes = encryptedBytes.size.toLong(),
            mimeType = mimeType
        )
    }

    private fun sha256File(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(HASH_BUFFER_BYTES)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return toHex(digest.digest())
    }

    private fun sha256Bytes(bytes: ByteArray): String =
        toHex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun toHex(digest: ByteArray): String {
        val hex = StringBuilder(digest.size * 2)
        for (b in digest) {
            val value = b.toInt() and 0xFF
            hex.append(HEX_CHARS[value ushr 4])
            hex.append(HEX_CHARS[value and 0x0F])
        }
        return hex.toString()
    }

    private fun moveAtomically(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    private fun extractDayDate(relativePath: String): String? {
        if (!relativePath.startsWith("days/")) return null
        val candidate = relativePath.removePrefix("days/").substringBefore('/')
        return candidate.takeIf { DATE_REGEX.matches(it) }
    }

    private fun mimeTypeForPath(relativePath: String): String {
        val ext = relativePath.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "json" -> "application/json"
            "jsonl" -> "application/x-ndjson"
            "txt" -> "text/plain"
            "md" -> "text/markdown"
            "webp" -> "image/webp"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "mp4" -> "video/mp4"
            "pdf" -> "application/pdf"
            "m4a" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            else -> "application/octet-stream"
        }
    }

    private fun sanitizeError(e: Exception): String = when (e) {
        is DriveHttpException -> "Drive request failed (HTTP ${e.statusCode})."
        else -> e.javaClass.simpleName.ifBlank { "SyncError" }
    }

    private fun buildDataDictionaryMarkdown(): String = buildString {
        appendLine("# Life OS Data Dictionary")
        appendLine()
        appendLine("Schema version: ${EventEnvelope.CURRENT_SCHEMA_VERSION}")
        appendLine()
        appendLine("## Folder Layout")
        appendLine("- `days/yyyy-MM-dd/events_screen.jsonl`: Screen interactive, keyguard, shutdown, and startup events.")
        appendLine("- `days/yyyy-MM-dd/events_app_session.jsonl`: Foreground app sessions split across the day cutoff.")
        appendLine("- `days/yyyy-MM-dd/events_web.jsonl`: Browser visit events (when enabled).")
        appendLine("- `days/yyyy-MM-dd/events_sleep_api.jsonl`: Raw Google Sleep API segment and classification events.")
        appendLine("- `days/yyyy-MM-dd/events_checkin.jsonl`: Mood, energy, stress, and context-tag check-ins.")
        appendLine("- `days/yyyy-MM-dd/events_misc.jsonl`: Charging snapshots, collector heartbeats, and auxiliary streams.")
        appendLine("- `days/yyyy-MM-dd/tasks.json`: Daily recurring and extra task instances for the logical day.")
        appendLine("- `days/yyyy-MM-dd/journal.json`: Daily reflection answers, free text, mood, and attachment references.")
        appendLine("- `days/yyyy-MM-dd/sleep.json`: Primary night and nap estimates with confidence and verification status.")
        appendLine("- `days/yyyy-MM-dd/rollup.json`: Precomputed daily metrics used by the dashboard.")
        appendLine("- `days/yyyy-MM-dd/media/*`: Compressed photos, transcoded videos, and attached files.")
        appendLine("- `_meta/manifest.json`: Deterministic SHA-256 index of backed-up day files.")
        appendLine("- `_meta/schema_version.txt`: Integer schema version of this backup.")
        appendLine()
        appendLine("## Event Envelope Fields")
        appendLine("- `id`: Deterministic UUID.")
        appendLine("- `ts_utc`: UTC epoch timestamp in milliseconds.")
        appendLine("- `tz_offset_min`: Local timezone offset from UTC in minutes.")
        appendLine("- `local_date`: Logical day (`yyyy-MM-dd`) computed using the configured day cutoff hour.")
        appendLine("- `stream`: Logical stream name (`screen`, `app_session`, `web`, `battery`, `sleep_api`, `heartbeat`, `notif_count`, `steps`, `checkin`).")
        appendLine("- `type`: Event type identifier within the stream.")
        appendLine("- `payload`: Stream-specific JSON object.")
        appendLine("- `source`: Producer identifier (e.g. `usage_stats`, `sleep_api`, `user`).")
        appendLine("- `schema_version`: Integer schema version.")
        appendLine("- `app_version`: App version name that recorded the event.")
    }

    @Serializable
    private data class BackupManifestFileEntry(
        @SerialName("relative_path") val relativePath: String,
        @SerialName("sha256") val sha256: String,
        @SerialName("size_bytes") val sizeBytes: Long
    )

    @Serializable
    private data class BackupManifestDocument(
        @SerialName("schema_version") val schemaVersion: Int,
        @SerialName("app_version") val appVersion: String,
        @SerialName("days") val days: List<String>,
        @SerialName("files") val files: List<BackupManifestFileEntry>
    )

    companion object {
        private const val META_DIR_NAME = "_meta"
        private const val HASH_BUFFER_BYTES = 64 * 1024
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_NOT_FOUND = 404
        private const val ERROR_CONSENT_REQUIRED = "Google Drive authorization required."
        private const val ERROR_AUTH_EXPIRED = "Google Drive authorization expired. Reconnect in Drive Backup."
        private val DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
        private val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
