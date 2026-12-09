package app.lifeos.core.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "relative_path")
    val relativePath: String,
    @ColumnInfo(name = "content_hash")
    val contentHash: String,
    @ColumnInfo(name = "drive_file_id")
    val driveFileId: String? = null,
    @ColumnInfo(name = "last_success_ts")
    val lastSuccessTs: Long? = null,
    @ColumnInfo(name = "last_error")
    val lastError: String? = null
)
