package app.lifeos.sync

import app.lifeos.core.db.entity.PendingDriveDeleteEntity
import app.lifeos.core.db.entity.SyncStateEntity

/**
 * Pure Kotlin deterministic sync planner.
 *
 * Invariants (per docs/DATA_SCHEMA.md Section 3 & Section 7):
 * - Compares per-file SHA-256 content hashes individually so editing one file (e.g. `journal.json`)
 *   never re-uploads unchanged media files.
 * - Schedules `pending_drive_deletes` first, plus any locally removed file that still has a
 *   `drive_file_id` recorded in `sync_state` (deduplicated by `drive_file_id`).
 * - Routes files `>= 5 MiB` or under `media/` to [UploadMode.RESUMABLE] and smaller non-media
 *   files to [UploadMode.MULTIPART].
 * - Retries any file whose previous sync failed (`last_error != null`), never succeeded
 *   (`last_success_ts == null`), or lacks a `drive_file_id`.
 * - Orders `_meta/` uploads after `days/` uploads so manifests reflect completed day backups.
 */
object SyncPlanner {

    const val RESUMABLE_THRESHOLD_BYTES: Long = 5L * 1024L * 1024L

    fun plan(
        localFiles: List<LocalSyncFile>,
        syncStates: List<SyncStateEntity>,
        pendingDeletes: List<PendingDriveDeleteEntity>
    ): SyncPlan {
        val stateByPath = syncStates.associateBy { normalizePath(it.relativePath) }
        val stateByDriveId = syncStates
            .mapNotNull { state ->
                val id = state.driveFileId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                id to state
            }
            .toMap()

        val localByPath = localFiles.associateBy { normalizePath(it.relativePath) }

        val deletes = mutableListOf<SyncAction.DeleteRemote>()
        val scheduledDeleteIds = mutableSetOf<String>()

        // 1. Explicit pending_drive_deletes first (ordered by queuedTs, then driveFileId).
        val sortedPendingDeletes = pendingDeletes.sortedWith(
            compareBy<PendingDriveDeleteEntity>({ it.queuedTs }, { it.driveFileId })
        )
        for (pending in sortedPendingDeletes) {
            val id = pending.driveFileId
            if (id.isNotBlank() && scheduledDeleteIds.add(id)) {
                val matchingState = stateByDriveId[id]
                deletes.add(
                    SyncAction.DeleteRemote(
                        driveFileId = id,
                        relativePath = matchingState?.relativePath?.let(::normalizePath)
                    )
                )
            }
        }

        // 2. Locally removed files that still have a remote drive_file_id in sync_state.
        val removedStates = syncStates
            .filter { normalizePath(it.relativePath) !in localByPath }
            .sortedBy { normalizePath(it.relativePath) }

        for (removed in removedStates) {
            val id = removed.driveFileId?.takeIf { it.isNotBlank() } ?: continue
            if (scheduledDeleteIds.add(id)) {
                deletes.add(
                    SyncAction.DeleteRemote(
                        driveFileId = id,
                        relativePath = normalizePath(removed.relativePath)
                    )
                )
            }
        }

        // 3. Evaluate local files deterministically (non-_meta first, then _meta, sorted by path).
        val sortedLocalFiles = localFiles
            .map { it.copy(relativePath = normalizePath(it.relativePath)) }
            .sortedWith(
                compareBy<LocalSyncFile>(
                    { isMetaPath(it.relativePath) },
                    { it.relativePath }
                )
            )

        val uploads = mutableListOf<SyncAction>()
        val skipped = mutableListOf<SyncAction.SkipUnchanged>()

        for (file in sortedLocalFiles) {
            val existing = stateByPath[file.relativePath]
            val existingDriveId = existing?.driveFileId?.takeIf { it.isNotBlank() }
            val mode = selectUploadMode(file)

            when {
                existing == null || existingDriveId == null -> {
                    uploads.add(
                        SyncAction.UploadNew(
                            file = file,
                            mode = mode
                        )
                    )
                }

                existing.contentHash != file.contentHash ||
                    !existing.lastError.isNullOrBlank() ||
                    existing.lastSuccessTs == null -> {
                    uploads.add(
                        SyncAction.UploadUpdate(
                            file = file,
                            driveFileId = existingDriveId,
                            mode = mode
                        )
                    )
                }

                else -> {
                    skipped.add(
                        SyncAction.SkipUnchanged(
                            relativePath = file.relativePath,
                            driveFileId = existingDriveId
                        )
                    )
                }
            }
        }

        return SyncPlan(
            deletes = deletes,
            uploads = uploads,
            skipped = skipped
        )
    }

    fun selectUploadMode(file: LocalSyncFile): UploadMode {
        val normalized = normalizePath(file.relativePath)
        val isMediaPath = normalized.startsWith("media/") || normalized.contains("/media/")
        return if (isMediaPath || file.sizeBytes >= RESUMABLE_THRESHOLD_BYTES) {
            UploadMode.RESUMABLE
        } else {
            UploadMode.MULTIPART
        }
    }

    internal fun normalizePath(path: String): String =
        path.replace('\\', '/').trimStart('/')

    private fun isMetaPath(normalizedPath: String): Boolean =
        normalizedPath.startsWith("_meta/")
}
