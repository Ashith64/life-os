package app.lifeos.core.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pending_drive_deletes")
data class PendingDriveDeleteEntity(
    @PrimaryKey
    @ColumnInfo(name = "drive_file_id")
    val driveFileId: String,
    @ColumnInfo(name = "queued_ts")
    val queuedTs: Long
)
