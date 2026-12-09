package app.lifeos.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.lifeos.core.db.entity.PendingDriveDeleteEntity
import app.lifeos.core.db.entity.SyncStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncDao {

    // --- sync_state ---

    @Query("SELECT * FROM sync_state ORDER BY relative_path ASC")
    fun observeAllSyncStates(): Flow<List<SyncStateEntity>>

    @Query("SELECT * FROM sync_state ORDER BY relative_path ASC")
    suspend fun getAllSyncStates(): List<SyncStateEntity>

    @Query("SELECT * FROM sync_state WHERE relative_path = :relativePath LIMIT 1")
    suspend fun getSyncStateByPath(relativePath: String): SyncStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(state: SyncStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncStates(states: List<SyncStateEntity>)

    @Query("DELETE FROM sync_state WHERE relative_path = :relativePath")
    suspend fun deleteSyncStateByPath(relativePath: String)

    @Query(
        "SELECT COUNT(*) FROM sync_state " +
            "WHERE drive_file_id IS NULL OR last_error IS NOT NULL OR last_success_ts IS NULL"
    )
    fun observePendingUploadCount(): Flow<Int>

    @Query("SELECT MAX(last_success_ts) FROM sync_state")
    fun observeLastSuccessTs(): Flow<Long?>

    @Query(
        "SELECT last_error FROM sync_state " +
            "WHERE last_error IS NOT NULL " +
            "ORDER BY COALESCE(last_success_ts, 0) DESC, relative_path ASC LIMIT 1"
    )
    fun observeLastError(): Flow<String?>

    // --- pending_drive_deletes ---

    @Query("SELECT * FROM pending_drive_deletes ORDER BY queued_ts ASC, drive_file_id ASC")
    fun observeAllPendingDeletes(): Flow<List<PendingDriveDeleteEntity>>

    @Query("SELECT * FROM pending_drive_deletes ORDER BY queued_ts ASC, drive_file_id ASC")
    suspend fun getAllPendingDeletes(): List<PendingDriveDeleteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueDelete(delete: PendingDriveDeleteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueDeletes(deletes: List<PendingDriveDeleteEntity>)

    @Query("DELETE FROM pending_drive_deletes WHERE drive_file_id = :driveFileId")
    suspend fun removePendingDeleteByDriveFileId(driveFileId: String)

    @Query("SELECT COUNT(*) FROM pending_drive_deletes")
    fun observePendingDeleteCount(): Flow<Int>
}
