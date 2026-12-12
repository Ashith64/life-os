package app.lifeos.core.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "sleep_nights",
    indices = [
        Index(value = ["night_date"])
    ]
)
data class SleepNightEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "night_date")
    val nightDate: String,
    @ColumnInfo(name = "bed_ts")
    val bedTs: Long,
    @ColumnInfo(name = "wake_ts")
    val wakeTs: Long,
    @ColumnInfo(name = "source")
    val source: String,
    @ColumnInfo(name = "confidence")
    val confidence: Float,
    @ColumnInfo(name = "verified")
    val verified: Boolean = false,
    @ColumnInfo(name = "awakenings")
    val awakenings: Int = 0,
    @ColumnInfo(name = "nap")
    val nap: Boolean = false,
    @ColumnInfo(name = "engine_version")
    val engineVersion: Int,
    @ColumnInfo(name = "quality")
    val quality: Int? = null
)
