package app.lifeos.core.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "events",
    indices = [
        Index(value = ["local_date", "stream"]),
        Index(value = ["stream", "ts_utc"])
    ]
)
data class EventEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "ts_utc")
    val tsUtc: Long,
    @ColumnInfo(name = "tz_offset_min")
    val tzOffsetMin: Int,
    @ColumnInfo(name = "local_date")
    val localDate: String,
    @ColumnInfo(name = "stream")
    val stream: String,
    @ColumnInfo(name = "type")
    val type: String,
    @ColumnInfo(name = "payload")
    val payload: String,
    @ColumnInfo(name = "source")
    val source: String,
    @ColumnInfo(name = "schema_version")
    val schemaVersion: Int,
    @ColumnInfo(name = "app_version")
    val appVersion: String
)
