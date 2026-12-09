package app.lifeos.core.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class DatabaseTableCounts(
    @ColumnInfo(name = "events_count") val eventsCount: Int = 0,
    @ColumnInfo(name = "task_templates_count") val taskTemplatesCount: Int = 0,
    @ColumnInfo(name = "task_instances_count") val taskInstancesCount: Int = 0,
    @ColumnInfo(name = "journal_questions_count") val journalQuestionsCount: Int = 0,
    @ColumnInfo(name = "journal_entries_count") val journalEntriesCount: Int = 0,
    @ColumnInfo(name = "attachments_count") val attachmentsCount: Int = 0,
    @ColumnInfo(name = "sleep_nights_count") val sleepNightsCount: Int = 0,
    @ColumnInfo(name = "daily_rollups_count") val dailyRollupsCount: Int = 0,
    @ColumnInfo(name = "sync_state_count") val syncStateCount: Int = 0,
    @ColumnInfo(name = "pending_drive_deletes_count") val pendingDriveDeletesCount: Int = 0
)

@Dao
interface DiagnosticsDao {

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM events) AS events_count,
            (SELECT COUNT(*) FROM task_templates) AS task_templates_count,
            (SELECT COUNT(*) FROM task_instances) AS task_instances_count,
            (SELECT COUNT(*) FROM journal_questions) AS journal_questions_count,
            (SELECT COUNT(*) FROM journal_entries) AS journal_entries_count,
            (SELECT COUNT(*) FROM attachments) AS attachments_count,
            (SELECT COUNT(*) FROM sleep_nights) AS sleep_nights_count,
            (SELECT COUNT(*) FROM daily_rollups) AS daily_rollups_count,
            (SELECT COUNT(*) FROM sync_state) AS sync_state_count,
            (SELECT COUNT(*) FROM pending_drive_deletes) AS pending_drive_deletes_count
        """
    )
    fun observeTableCounts(): Flow<DatabaseTableCounts>
}
