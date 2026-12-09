package app.lifeos.core.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "journal_entries",
    indices = [
        Index(value = ["local_date"], unique = true)
    ]
)
data class JournalEntryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "local_date")
    val localDate: String,
    @ColumnInfo(name = "answers")
    val answers: String,
    @ColumnInfo(name = "free_text")
    val freeText: String,
    @ColumnInfo(name = "mood")
    val mood: Int? = null
)
