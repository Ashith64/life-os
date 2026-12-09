package app.lifeos.core.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "daily_rollups")
data class DailyRollupEntity(
    @PrimaryKey
    @ColumnInfo(name = "local_date")
    val localDate: String,
    @ColumnInfo(name = "metrics")
    val metrics: String,
    @ColumnInfo(name = "rollup_version")
    val rollupVersion: Int
)
