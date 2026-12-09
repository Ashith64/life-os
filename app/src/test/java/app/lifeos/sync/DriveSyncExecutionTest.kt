package app.lifeos.sync

import app.lifeos.core.db.entity.PendingDriveDeleteEntity
import app.lifeos.core.db.entity.SyncStateEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class DriveSyncExecutionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun ensureFolderHierarchyIsIdempotentAndReusesExistingFolders() = runTest {
        val fakeDrive = FakeDriveRemoteClient()

        val rootId1 = fakeDrive.ensureRootFolder("LifeLog")
        val rootId2 = fakeDrive.ensureRootFolder("LifeLog")
        assertEquals(rootId1, rootId2)

        val mediaFolder1 = fakeDrive.ensureFolderHierarchy(rootId1, "days/2026-12-09/media")
        val mediaFolder2 = fakeDrive.ensureFolderHierarchy(rootId1, "days/2026-12-09/media")
        val metaFolder = fakeDrive.ensureFolderHierarchy(rootId1, "_meta")

        assertEquals(mediaFolder1, mediaFolder2)
        assertTrue(mediaFolder1 != metaFolder)
        // Expected unique folders: LifeLog, days, days/2026-12-09, days/2026-12-09/media, _meta
        assertEquals(5, fakeDrive.folderCount)
    }

    @Test
    fun executesPlanRoutingMultipartAndResumableUploadsCorrectly() = runTest {
        val fakeDrive = FakeDriveRemoteClient()
        val lifeLogRoot = tempFolder.newFolder("LifeLog")

        val journalFile = writeTempFile(lifeLogRoot, "days/2026-12-09/journal.json", """{"text":"hello"}""")
        val photoFile = writeTempFile(lifeLogRoot, "days/2026-12-09/media/photo_081500.webp", "webp-binary-data")
        val manifestFile = writeTempFile(lifeLogRoot, "_meta/manifest.json", """{"v":1}""")

        val localFiles = listOf(
            LocalSyncFile("days/2026-12-09/journal.json", "h-journal", journalFile.length(), "application/json"),
            LocalSyncFile("days/2026-12-09/media/photo_081500.webp", "h-photo", photoFile.length(), "image/webp"),
            LocalSyncFile("_meta/manifest.json", "h-manifest", manifestFile.length(), "application/json")
        )

        val syncStates = mutableMapOf<String, SyncStateEntity>()
        val pendingDeletes = mutableMapOf<String, PendingDriveDeleteEntity>()

        val result = runSyncCycle(
            lifeLogRoot = lifeLogRoot,
            localFiles = localFiles,
            syncStates = syncStates,
            pendingDeletes = pendingDeletes,
            drive = fakeDrive,
            nowTs = 1_700_000_000_000L
        )

        assertTrue(result.isSuccess)
        assertEquals(3, result.uploadedCount)
        assertEquals(0, result.failedCount)

        // Small JSON files used multipart; media file used resumable
        assertEquals(
            listOf("journal.json", "manifest.json"),
            fakeDrive.multipartUploadCalls.map { it.fileName }
        )
        assertEquals(
            listOf("photo_081500.webp"),
            fakeDrive.resumableUploadCalls.map { it.fileName }
        )

        // Verify recursive listing reflects exact LifeLog relative paths
        val rootId = fakeDrive.ensureRootFolder()
        val remoteFiles = fakeDrive.listFilesRecursive(rootId)
        assertEquals(
            listOf(
                "_meta/manifest.json",
                "days/2026-12-09/journal.json",
                "days/2026-12-09/media/photo_081500.webp"
            ),
            remoteFiles.map { it.relativePath }
        )

        // Verify download round-trip reproduces exact bytes
        val downloadTarget = File(tempFolder.root, "restored_photo.webp")
        val remotePhoto = remoteFiles.first { it.relativePath.endsWith("photo_081500.webp") }
        fakeDrive.downloadFile(remotePhoto.driveFileId, downloadTarget)
        assertArrayEquals(photoFile.readBytes(), downloadTarget.readBytes())
    }

    @Test
    fun clearsPendingDeletesOn204And404AndRetainsOnServerError() = runTest {
        val fakeDrive = FakeDriveRemoteClient()
        val lifeLogRoot = tempFolder.newFolder("LifeLog")

        // Seed two files remotely
        val rootId = fakeDrive.ensureRootFolder()
        val dayFolder = fakeDrive.ensureFolderHierarchy(rootId, "days/2026-12-09")
        val f1 = writeTempFile(lifeLogRoot, "days/2026-12-09/f1.json", "1")
        val f2 = writeTempFile(lifeLogRoot, "days/2026-12-09/f2.json", "2")
        val idExisting = fakeDrive.uploadMultipart(dayFolder, "f1.json", "application/json", f1)
        val idServerFail = fakeDrive.uploadMultipart(dayFolder, "f2.json", "application/json", f2)
        f1.delete()
        f2.delete()

        val syncStates = mutableMapOf(
            "days/2026-12-09/f1.json" to SyncStateEntity("days/2026-12-09/f1.json", "h1", idExisting, 100L),
            "days/2026-12-09/f2.json" to SyncStateEntity("days/2026-12-09/f2.json", "h2", idServerFail, 100L)
        )
        val pendingDeletes = mutableMapOf(
            idExisting to PendingDriveDeleteEntity(idExisting, queuedTs = 10L),
            "drive-already-deleted-404" to PendingDriveDeleteEntity("drive-already-deleted-404", queuedTs = 20L),
            idServerFail to PendingDriveDeleteEntity(idServerFail, queuedTs = 30L)
        )

        // Simulate HTTP 503 on idServerFail delete
        fakeDrive.failDeleteOnceForId[idServerFail] = DriveHttpException(503, "Service Unavailable")

        val firstRun = runSyncCycle(
            lifeLogRoot = lifeLogRoot,
            localFiles = emptyList(),
            syncStates = syncStates,
            pendingDeletes = pendingDeletes,
            drive = fakeDrive,
            nowTs = 200L
        )

        assertFalse(firstRun.isSuccess)
        assertEquals(2, firstRun.deletedCount) // 204 + 404 both cleared
        assertEquals(1, firstRun.failedCount)
        assertNull(pendingDeletes[idExisting])
        assertNull(pendingDeletes["drive-already-deleted-404"])
        assertTrue(pendingDeletes.containsKey(idServerFail))
        assertFalse(syncStates.containsKey("days/2026-12-09/f1.json"))

        // Second run retries the failed delete and clears it
        val secondRun = runSyncCycle(
            lifeLogRoot = lifeLogRoot,
            localFiles = emptyList(),
            syncStates = syncStates,
            pendingDeletes = pendingDeletes,
            drive = fakeDrive,
            nowTs = 300L
        )

        assertTrue(secondRun.isSuccess)
        assertEquals(1, secondRun.deletedCount)
        assertTrue(pendingDeletes.isEmpty())
        assertTrue(syncStates.isEmpty())
        assertTrue(fakeDrive.listFilesRecursive(rootId).isEmpty())
    }

    @Test
    fun authRetryClearsStaleTokenAndRetriesOnceOnHttp401() = runTest {
        val fakeTokens = FakeDriveTokenProvider(
            initialToken = "stale-token-1",
            refreshedToken = "fresh-token-2"
        )
        val restClient = DriveRestClient(tokenProvider = fakeTokens)

        val seenTokens = mutableListOf<String>()
        val result = restClient.executeWithAuthRetry { token ->
            seenTokens.add(token)
            if (token == "stale-token-1") {
                throw DriveHttpException(401, "Unauthorized", isRetryable = false)
            }
            "ok-with-$token"
        }

        assertEquals("ok-with-fresh-token-2", result)
        assertEquals(listOf("stale-token-1", "fresh-token-2"), seenTokens)
        assertEquals(listOf("stale-token-1"), fakeTokens.clearedTokens)
        assertEquals(1, fakeTokens.authorizeCalls)
        assertEquals(1, fakeTokens.clearAndReauthorizeCalls)
    }

    @Test
    fun authRetryDoesNotLoopIfRetryAlsoReturnsHttp401() = runTest {
        val fakeTokens = FakeDriveTokenProvider(
            initialToken = "token-1",
            refreshedToken = "token-2"
        )
        val restClient = DriveRestClient(tokenProvider = fakeTokens)

        var attempts = 0
        var caught: DriveHttpException? = null
        try {
            restClient.executeWithAuthRetry<String> {
                attempts++
                throw DriveHttpException(401, "Still Unauthorized", isRetryable = false)
            }
        } catch (e: DriveHttpException) {
            caught = e
        }

        assertEquals(401, caught?.statusCode)
        assertEquals(2, attempts) // initial attempt + exactly 1 retry
        assertEquals(1, fakeTokens.clearAndReauthorizeCalls)
    }

    @Test
    fun interruptedSyncReplayCompletesWithZeroRemoteDuplicates() = runTest {
        val fakeDrive = FakeDriveRemoteClient()
        val lifeLogRoot = tempFolder.newFolder("LifeLog")

        val f1 = writeTempFile(lifeLogRoot, "days/2026-12-09/events_screen.jsonl", """{"id":"1"}""")
        val f2 = writeTempFile(lifeLogRoot, "days/2026-12-09/journal.json", """{"id":"2"}""")
        val f3 = writeTempFile(lifeLogRoot, "days/2026-12-09/media/photo_081500.webp", "photo-bytes")

        val localFiles = listOf(
            LocalSyncFile("days/2026-12-09/events_screen.jsonl", "hash-1", f1.length(), "application/x-ndjson"),
            LocalSyncFile("days/2026-12-09/journal.json", "hash-2", f2.length(), "application/json"),
            LocalSyncFile("days/2026-12-09/media/photo_081500.webp", "hash-3", f3.length(), "image/webp")
        )

        val syncStates = mutableMapOf<String, SyncStateEntity>()
        val pendingDeletes = mutableMapOf<String, PendingDriveDeleteEntity>()

        // Simulate airplane mode / transient 503 hitting on the 2nd file ("journal.json")
        fakeDrive.failUploadOnceForName["journal.json"] = DriveHttpException(503, "Offline")

        val interruptedRun = runSyncCycle(
            lifeLogRoot = lifeLogRoot,
            localFiles = localFiles,
            syncStates = syncStates,
            pendingDeletes = pendingDeletes,
            drive = fakeDrive,
            nowTs = 1_000L
        )

        assertFalse(interruptedRun.isSuccess)
        assertEquals(2, interruptedRun.uploadedCount) // events_screen + photo succeeded
        assertEquals(1, interruptedRun.failedCount) // journal failed
        assertEquals(null, syncStates["days/2026-12-09/journal.json"]?.driveFileId)
        assertTrue(syncStates["days/2026-12-09/journal.json"]?.lastError != null)

        // Network recovers: replay sync cycle
        val recoveryRun = runSyncCycle(
            lifeLogRoot = lifeLogRoot,
            localFiles = localFiles,
            syncStates = syncStates,
            pendingDeletes = pendingDeletes,
            drive = fakeDrive,
            nowTs = 2_000L
        )

        assertTrue(recoveryRun.isSuccess)
        assertEquals(1, recoveryRun.uploadedCount) // only journal.json retried
        assertEquals(2, recoveryRun.skippedCount) // events_screen + photo skipped
        assertEquals(0, recoveryRun.failedCount)

        // Third run: completely idle, zero uploads
        val idleRun = runSyncCycle(
            lifeLogRoot = lifeLogRoot,
            localFiles = localFiles,
            syncStates = syncStates,
            pendingDeletes = pendingDeletes,
            drive = fakeDrive,
            nowTs = 3_000L
        )
        assertTrue(idleRun.isSuccess)
        assertEquals(0, idleRun.uploadedCount)
        assertEquals(3, idleRun.skippedCount)

        // Confirm zero duplicate files exist on Drive
        val rootId = fakeDrive.ensureRootFolder()
        val remoteFiles = fakeDrive.listFilesRecursive(rootId)
        assertEquals(3, remoteFiles.size)
        assertEquals(remoteFiles.map { it.relativePath }.toSet().size, remoteFiles.size)
    }

    private suspend fun runSyncCycle(
        lifeLogRoot: File,
        localFiles: List<LocalSyncFile>,
        syncStates: MutableMap<String, SyncStateEntity>,
        pendingDeletes: MutableMap<String, PendingDriveDeleteEntity>,
        drive: DriveRemoteClient,
        nowTs: Long
    ): DriveSyncSummary {
        val plan = SyncPlanner.plan(
            localFiles = localFiles,
            syncStates = syncStates.values.toList(),
            pendingDeletes = pendingDeletes.values.toList()
        )
        val rootFolderId = drive.ensureRootFolder()
        var uploaded = 0
        var deleted = 0
        var failed = 0
        var lastError: String? = null

        for (action in plan.orderedActions) {
            when (action) {
                is SyncAction.DeleteRemote -> {
                    try {
                        drive.deleteFile(action.driveFileId)
                        pendingDeletes.remove(action.driveFileId)
                        action.relativePath?.let { syncStates.remove(it) }
                        deleted++
                    } catch (e: Exception) {
                        failed++
                        lastError = e.message
                    }
                }

                is SyncAction.UploadNew -> {
                    val file = File(lifeLogRoot, action.file.relativePath)
                    val parentDir = action.file.relativePath.substringBeforeLast('/', "")
                    val fileName = action.file.relativePath.substringAfterLast('/')
                    try {
                        val parentFolderId = drive.ensureFolderHierarchy(rootFolderId, parentDir)
                        val driveId = when (action.mode) {
                            UploadMode.MULTIPART -> drive.uploadMultipart(
                                parentFolderId,
                                fileName,
                                action.file.mimeType,
                                file,
                                existingDriveFileId = null
                            )

                            UploadMode.RESUMABLE -> drive.uploadResumable(
                                parentFolderId,
                                fileName,
                                action.file.mimeType,
                                file,
                                existingDriveFileId = null
                            )
                        }
                        syncStates[action.file.relativePath] = SyncStateEntity(
                            relativePath = action.file.relativePath,
                            contentHash = action.file.contentHash,
                            driveFileId = driveId,
                            lastSuccessTs = nowTs,
                            lastError = null
                        )
                        uploaded++
                    } catch (e: Exception) {
                        syncStates[action.file.relativePath] = SyncStateEntity(
                            relativePath = action.file.relativePath,
                            contentHash = action.file.contentHash,
                            driveFileId = null,
                            lastSuccessTs = null,
                            lastError = e.message ?: "Upload error"
                        )
                        failed++
                        lastError = e.message
                    }
                }

                is SyncAction.UploadUpdate -> {
                    val file = File(lifeLogRoot, action.file.relativePath)
                    val parentDir = action.file.relativePath.substringBeforeLast('/', "")
                    val fileName = action.file.relativePath.substringAfterLast('/')
                    try {
                        val parentFolderId = drive.ensureFolderHierarchy(rootFolderId, parentDir)
                        val driveId = when (action.mode) {
                            UploadMode.MULTIPART -> drive.uploadMultipart(
                                parentFolderId,
                                fileName,
                                action.file.mimeType,
                                file,
                                existingDriveFileId = action.driveFileId
                            )

                            UploadMode.RESUMABLE -> drive.uploadResumable(
                                parentFolderId,
                                fileName,
                                action.file.mimeType,
                                file,
                                existingDriveFileId = action.driveFileId
                            )
                        }
                        syncStates[action.file.relativePath] = SyncStateEntity(
                            relativePath = action.file.relativePath,
                            contentHash = action.file.contentHash,
                            driveFileId = driveId,
                            lastSuccessTs = nowTs,
                            lastError = null
                        )
                        uploaded++
                    } catch (e: Exception) {
                        syncStates[action.file.relativePath] = SyncStateEntity(
                            relativePath = action.file.relativePath,
                            contentHash = action.file.contentHash,
                            driveFileId = action.driveFileId,
                            lastSuccessTs = syncStates[action.file.relativePath]?.lastSuccessTs,
                            lastError = e.message ?: "Upload error"
                        )
                        failed++
                        lastError = e.message
                    }
                }

                is SyncAction.SkipUnchanged -> Unit
            }
        }

        return DriveSyncSummary(
            uploadedCount = uploaded,
            deletedCount = deleted,
            skippedCount = plan.skipped.size,
            failedCount = failed,
            completedAtUtc = nowTs,
            quota = drive.getStorageQuota(),
            lastError = lastError
        )
    }

    private fun writeTempFile(root: File, relativePath: String, content: String): File {
        val file = File(root, relativePath)
        file.parentFile?.mkdirs()
        file.writeText(content)
        return file
    }

    private class FakeDriveTokenProvider(
        private val initialToken: String,
        private val refreshedToken: String
    ) : DriveTokenProvider {
        var authorizeCalls = 0
        var clearAndReauthorizeCalls = 0
        val clearedTokens = mutableListOf<String>()

        override suspend fun authorize(): DriveAuthState {
            authorizeCalls++
            return DriveAuthState.Authorized(initialToken)
        }

        override suspend fun clearAndReauthorize(staleToken: String): DriveAuthState {
            clearAndReauthorizeCalls++
            clearedTokens.add(staleToken)
            return DriveAuthState.Authorized(refreshedToken)
        }
    }

    private class FakeDriveRemoteClient : DriveRemoteClient {

        data class UploadCall(
            val parentFolderId: String,
            val fileName: String,
            val mimeType: String,
            val existingDriveFileId: String?
        )

        private data class StoredFolder(
            val id: String,
            val parentId: String,
            val name: String
        )

        private data class StoredFile(
            val id: String,
            val parentId: String,
            val name: String,
            val mimeType: String,
            val bytes: ByteArray
        )

        private var idCounter = 0
        private val folders = mutableMapOf<String, StoredFolder>()
        private val files = mutableMapOf<String, StoredFile>()

        val multipartUploadCalls = mutableListOf<UploadCall>()
        val resumableUploadCalls = mutableListOf<UploadCall>()
        val failUploadOnceForName = mutableMapOf<String, Exception>()
        val failDeleteOnceForId = mutableMapOf<String, Exception>()

        val folderCount: Int get() = folders.size

        override suspend fun ensureRootFolder(folderName: String): String {
            val existing = folders.values.firstOrNull { it.parentId == "root" && it.name == folderName }
            if (existing != null) return existing.id
            val id = nextId("folder")
            folders[id] = StoredFolder(id = id, parentId = "root", name = folderName)
            return id
        }

        override suspend fun ensureFolderHierarchy(rootFolderId: String, relativeDir: String): String {
            val segments = relativeDir
                .replace('\\', '/')
                .split('/')
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            var currentParent = rootFolderId
            for (segment in segments) {
                val existing = folders.values.firstOrNull {
                    it.parentId == currentParent && it.name == segment
                }
                currentParent = if (existing != null) {
                    existing.id
                } else {
                    val id = nextId("folder")
                    folders[id] = StoredFolder(id = id, parentId = currentParent, name = segment)
                    id
                }
            }
            return currentParent
        }

        override suspend fun uploadMultipart(
            parentFolderId: String,
            fileName: String,
            mimeType: String,
            localFile: File,
            existingDriveFileId: String?
        ): String {
            multipartUploadCalls.add(UploadCall(parentFolderId, fileName, mimeType, existingDriveFileId))
            return performUpload(parentFolderId, fileName, mimeType, localFile, existingDriveFileId)
        }

        override suspend fun uploadResumable(
            parentFolderId: String,
            fileName: String,
            mimeType: String,
            localFile: File,
            existingDriveFileId: String?
        ): String {
            resumableUploadCalls.add(UploadCall(parentFolderId, fileName, mimeType, existingDriveFileId))
            return performUpload(parentFolderId, fileName, mimeType, localFile, existingDriveFileId)
        }

        private fun performUpload(
            parentFolderId: String,
            fileName: String,
            mimeType: String,
            localFile: File,
            existingDriveFileId: String?
        ): String {
            failUploadOnceForName.remove(fileName)?.let { throw it }

            val bytes = localFile.readBytes()
            if (!existingDriveFileId.isNullOrBlank()) {
                val existing = files[existingDriveFileId]
                    ?: throw DriveHttpException(404, "Not Found")
                files[existingDriveFileId] = existing.copy(
                    name = fileName,
                    mimeType = mimeType,
                    bytes = bytes
                )
                return existingDriveFileId
            }

            val id = nextId("file")
            files[id] = StoredFile(
                id = id,
                parentId = parentFolderId,
                name = fileName,
                mimeType = mimeType,
                bytes = bytes
            )
            return id
        }

        override suspend fun deleteFile(driveFileId: String): RemoteDeleteResult {
            failDeleteOnceForId.remove(driveFileId)?.let { throw it }
            return if (files.remove(driveFileId) != null) {
                RemoteDeleteResult.DELETED
            } else {
                RemoteDeleteResult.ALREADY_NOT_FOUND
            }
        }

        override suspend fun getStorageQuota(): DriveQuotaInfo {
            val used = files.values.sumOf { it.bytes.size.toLong() }
            return DriveQuotaInfo(
                usageBytes = used,
                limitBytes = 15L * 1024L * 1024L * 1024L
            )
        }

        override suspend fun listFilesRecursive(rootFolderId: String): List<DriveRemoteFile> {
            val results = mutableListOf<DriveRemoteFile>()
            val queue = ArrayDeque<Pair<String, String>>()
            queue.addLast(rootFolderId to "")

            while (queue.isNotEmpty()) {
                val (folderId, prefix) = queue.removeFirst()
                val childFolders = folders.values.filter { it.parentId == folderId }
                for (sub in childFolders) {
                    val rel = if (prefix.isEmpty()) sub.name else "$prefix/${sub.name}"
                    queue.addLast(sub.id to rel)
                }
                val childFiles = files.values.filter { it.parentId == folderId }
                for (f in childFiles) {
                    val rel = if (prefix.isEmpty()) f.name else "$prefix/${f.name}"
                    results.add(
                        DriveRemoteFile(
                            driveFileId = f.id,
                            name = f.name,
                            relativePath = rel,
                            mimeType = f.mimeType,
                            sizeBytes = f.bytes.size.toLong()
                        )
                    )
                }
            }
            return results.sortedBy { it.relativePath }
        }

        override suspend fun downloadFile(driveFileId: String, targetFile: File) {
            val stored = files[driveFileId] ?: throw IOException("Remote file not found: $driveFileId")
            targetFile.parentFile?.mkdirs()
            targetFile.writeBytes(stored.bytes)
        }

        private fun nextId(prefix: String): String {
            idCounter++
            return "$prefix-$idCounter"
        }
    }
}
