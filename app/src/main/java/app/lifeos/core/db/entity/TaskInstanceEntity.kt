package app.lifeos.core.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "task_instances",
    indices = [
        Index(value = ["date"]),
        Index(value = ["template_id"])
    ]
)
data class TaskInstanceEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "date")
    val date: String,
    @ColumnInfo(name = "template_id")
    val templateId: Long? = null,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "completed_ts")
    val completedTs: Long? = null,
    @ColumnInfo(name = "origin_date")
    val originDate: String,
    @ColumnInfo(name = "days_overdue")
    val daysOverdue: Int = 0,
    @ColumnInfo(name = "carry_over")
    val carryOver: Boolean = false,
    @ColumnInfo(name = "is_extra")
    val isExtra: Boolean = false
)
