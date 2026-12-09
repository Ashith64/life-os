package app.lifeos.sync

import app.lifeos.core.db.entity.PendingDriveDeleteEntity
import app.lifeos.core.db.entity.SyncStateEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncPlannerTest {

    @Test
    fun skipsAllUnchangedFilesWithMatchingHashes() {
        val localFiles = listOf(
            LocalSyncFile(
                relativePath = "days/2026-12-09/journal.json",
                contentHash = "hash-journal-1",
                sizeBytes = 1_200L,
                mimeType = "application/json"
            ),
            LocalSyncFile(
                relativePath = "days/2026-12-09/media/photo_081500.webp",
                contentHash = "hash-photo-1",
                sizeBytes = 420_000L,
                mimeType = "image/webp"
            ),
            LocalSyncFile(
                relativePath = "_meta/manifest.json",
                contentHash = "hash-manifest-1",
                sizeBytes = 800L,
                mimeType = "application/json"
            )
        )
        val syncStates = listOf(
            SyncStateEntity(
                relativePath = "days/2026-12-09/journal.json",
                contentHash = "hash-journal-1",
                driveFileId = "drive-journal",
                lastSuccessTs = 1_700_000_000_000L,
                lastError = null
            ),
            SyncStateEntity(
                relativePath = "days/2026-12-09/media/photo_081500.webp",
                contentHash = "hash-photo-1",
                driveFileId = "drive-photo",
                lastSuccessTs = 1_700_000_000_000L,
                lastError = null
            ),
            SyncStateEntity(
                relativePath = "_meta/manifest.json",
                contentHash = "hash-manifest-1",
                driveFileId = "drive-manifest",
                lastSuccessTs = 1_700_000_000_000L,
                lastError = null
            )
        )

        val plan = SyncPlanner.plan(
            localFiles = localFiles,
            syncStates = syncStates,
            pendingDeletes = emptyList()
        )

        assertFalse(plan.hasPendingWork)
        assertTrue(plan.deletes.isEmpty())
        assertTrue(plan.uploads.isEmpty())
        assertEquals(3, plan.skipped.size)
        assertEquals(
            listOf(
                "days/2026-12-09/journal.json",
                "days/2026-12-09/media/photo_081500.webp",
                "_meta/manifest.json"
            ),
            plan.skipped.map { it.relativePath }
        )
    }

    @Test
    fun editingJournalOnlyUploadsChangedFilesAndNeverReuploadsMedia() {
        val localFiles = listOf(
            LocalSyncFile(
                relativePath = "_meta/manifest.json",
                contentHash = "hash-manifest-2",
                sizeBytes = 900L,
                mimeType = "application/json"
            ),
            LocalSyncFile(
                relativePath = "days/2026-12-09/journal.json",
                contentHash = "hash-journal-2",
                sizeBytes = 1_450L,
                mimeType = "application/json"
            ),
            LocalSyncFile(
                relativePath = "days/2026-12-09/media/video_204200.mp4",
                contentHash = "hash-video-1",
                sizeBytes = 18_000_000L,
                mimeType = "video/mp4"
            )
        )
        val syncStates = listOf(
            SyncStateEntity(
                relativePath = "days/2026-12-09/journal.json",
                contentHash = "hash-journal-1",
                driveFileId = "drive-journal",
                lastSuccessTs = 1_700_000_000_000L
            ),
            SyncStateEntity(
                relativePath = "days/2026-12-09/media/video_204200.mp4",
                contentHash = "hash-video-1",
                driveFileId = "drive-video",
                lastSuccessTs = 1_700_000_000_000L
            ),
            SyncStateEntity(
                relativePath = "_meta/manifest.json",
                contentHash = "hash-manifest-1",
                driveFileId = "drive-manifest",
                lastSuccessTs = 1_700_000_000_000L
            )
        )

        val plan = SyncPlanner.plan(
            localFiles = localFiles,
            syncStates = syncStates,
            pendingDeletes = emptyList()
        )

        assertTrue(plan.hasPendingWork)
        assertEquals(1, plan.skipped.size)
        assertEquals("days/2026-12-09/media/video_204200.mp4", plan.skipped[0].relativePath)

        // Day files are ordered before _meta/ files.
        assertEquals(2, plan.uploads.size)
        val firstUpload = plan.uploads[0] as SyncAction.UploadUpdate
        assertEquals("days/2026-12-09/journal.json", firstUpload.file.relativePath)
        assertEquals("drive-journal", firstUpload.driveFileId)
        assertEquals(UploadMode.MULTIPART, firstUpload.mode)

        val secondUpload = plan.uploads[1] as SyncAction.UploadUpdate
        assertEquals("_meta/manifest.json", secondUpload.file.relativePath)
        assertEquals("drive-manifest", secondUpload.driveFileId)
        assertEquals(UploadMode.MULTIPART, secondUpload.mode)
    }

    @Test
    fun selectsResumableForMediaAndLargeFilesAndMultipartForSmallJson() {
        val localFiles = listOf(
            LocalSyncFile(
                relativePath = "days/2026-12-09/tasks.json",
                contentHash = "h1",
                sizeBytes = 2_048L,
                mimeType = "application/json"
            ),
            LocalSyncFile(
                relativePath = "days/2026-12-09/media/photo_081500.webp",
                contentHash = "h2",
                sizeBytes = 120_000L, // Small media still uses resumable
                mimeType = "image/webp"
            ),
            LocalSyncFile(
                relativePath = "days/2026-12-09/events_screen.jsonl",
                contentHash = "h3",
                sizeBytes = SyncPlanner.RESUMABLE_THRESHOLD_BYTES, // Exactly 5 MiB -> resumable
                mimeType = "application/x-ndjson"
            )
        )

        val plan = SyncPlanner.plan(
            localFiles = localFiles,
            syncStates = emptyList(),
            pendingDeletes = emptyList()
        )

        val modesByPath = plan.uploads
            .filterIsInstance<SyncAction.UploadNew>()
            .associate { it.file.relativePath to it.mode }

        assertEquals(UploadMode.MULTIPART, modesByPath["days/2026-12-09/tasks.json"])
        assertEquals(UploadMode.RESUMABLE, modesByPath["days/2026-12-09/media/photo_081500.webp"])
        assertEquals(UploadMode.RESUMABLE, modesByPath["days/2026-12-09/events_screen.jsonl"])
    }

    @Test
    fun schedulesPendingDeletesFirstAndDeduplicatesLocallyRemovedFiles() {
        val localFiles = listOf(
            LocalSyncFile(
                relativePath = "days/2026-12-09/tasks.json",
                contentHash = "hash-tasks-new",
                sizeBytes = 512L,
                mimeType = "application/json"
            )
        )
        val syncStates = listOf(
            // Already explicitly queued in pending_drive_deletes
            SyncStateEntity(
                relativePath = "days/2026-12-09/media/deleted_photo.webp",
                contentHash = "hash-del-1",
                driveFileId = "drive-del-1",
                lastSuccessTs = 1_700_000_000_000L
            ),
            // Removed locally but not yet in pending_drive_deletes
            SyncStateEntity(
                relativePath = "days/2026-12-08/journal.json",
                contentHash = "hash-del-2",
                driveFileId = "drive-del-2",
                lastSuccessTs = 1_700_000_000_000L
            ),
            // Removed locally and never uploaded (no driveFileId) -> should not schedule delete
            SyncStateEntity(
                relativePath = "days/2026-12-08/sleep.json",
                contentHash = "hash-never-uploaded",
                driveFileId = null,
                lastSuccessTs = null
            )
        )
        val pendingDeletes = listOf(
            PendingDriveDeleteEntity(driveFileId = "drive-del-1", queuedTs = 200L),
            PendingDriveDeleteEntity(driveFileId = "drive-orphan-0", queuedTs = 100L)
        )

        val plan = SyncPlanner.plan(
            localFiles = localFiles,
            syncStates = syncStates,
            pendingDeletes = pendingDeletes
        )

        // Deletes appear before uploads in orderedActions
        assertEquals(3, plan.deletes.size)
        assertEquals(
            listOf("drive-orphan-0", "drive-del-1", "drive-del-2"),
            plan.deletes.map { it.driveFileId }
        )
        assertEquals(null, plan.deletes[0].relativePath)
        assertEquals("days/2026-12-09/media/deleted_photo.webp", plan.deletes[1].relativePath)
        assertEquals("days/2026-12-08/journal.json", plan.deletes[2].relativePath)

        assertEquals(4, plan.orderedActions.size)
        assertTrue(plan.orderedActions[0] is SyncAction.DeleteRemote)
        assertTrue(plan.orderedActions[1] is SyncAction.DeleteRemote)
        assertTrue(plan.orderedActions[2] is SyncAction.DeleteRemote)
        assertTrue(plan.orderedActions[3] is SyncAction.UploadNew)
    }

    @Test
    fun retriesPartialFailuresAndNullDriveIdsEvenWhenContentHashMatches() {
        val localFiles = listOf(
            LocalSyncFile(
                relativePath = "days/2026-12-09/events_screen.jsonl",
                contentHash = "hash-1",
                sizeBytes = 10_000L,
                mimeType = "application/x-ndjson"
            ),
            LocalSyncFile(
                relativePath = "days/2026-12-09/journal.json",
                contentHash = "hash-2",
                sizeBytes = 1_500L,
                mimeType = "application/json"
            ),
            LocalSyncFile(
                relativePath = "days/2026-12-09/sleep.json",
                contentHash = "hash-3",
                sizeBytes = 900L,
                mimeType = "application/json"
            )
        )
        val syncStates = listOf(
            // Failed before obtaining a Drive file ID -> UploadNew
            SyncStateEntity(
                relativePath = "days/2026-12-09/events_screen.jsonl",
                contentHash = "hash-1",
                driveFileId = null,
                lastSuccessTs = null,
                lastError = "HTTP 503"
            ),
            // Had a Drive file ID, but last update failed -> UploadUpdate retry
            SyncStateEntity(
                relativePath = "days/2026-12-09/journal.json",
                contentHash = "hash-2",
                driveFileId = "drive-journal",
                lastSuccessTs = 1_700_000_000_000L,
                lastError = "SocketTimeoutException"
            ),
            // Had a Drive file ID, but never recorded lastSuccessTs -> UploadUpdate retry
            SyncStateEntity(
                relativePath = "days/2026-12-09/sleep.json",
                contentHash = "hash-3",
                driveFileId = "drive-sleep",
                lastSuccessTs = null,
                lastError = null
            )
        )

        val plan = SyncPlanner.plan(
            localFiles = localFiles,
            syncStates = syncStates,
            pendingDeletes = emptyList()
        )

        assertTrue(plan.skipped.isEmpty())
        assertEquals(3, plan.uploads.size)

        val screenAction = plan.uploads[0] as SyncAction.UploadNew
        assertEquals("days/2026-12-09/events_screen.jsonl", screenAction.file.relativePath)

        val journalAction = plan.uploads[1] as SyncAction.UploadUpdate
        assertEquals("days/2026-12-09/journal.json", journalAction.file.relativePath)
        assertEquals("drive-journal", journalAction.driveFileId)

        val sleepAction = plan.uploads[2] as SyncAction.UploadUpdate
        assertEquals("days/2026-12-09/sleep.json", sleepAction.file.relativePath)
        assertEquals("drive-sleep", sleepAction.driveFileId)
    }
}
