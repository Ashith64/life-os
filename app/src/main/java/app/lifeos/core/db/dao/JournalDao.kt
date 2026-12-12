package app.lifeos.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import app.lifeos.core.db.entity.AttachmentEntity
import app.lifeos.core.db.entity.JournalEntryEntity
import app.lifeos.core.db.entity.JournalQuestionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface JournalDao {

    @Query("SELECT * FROM journal_questions ORDER BY active DESC, sort_order ASC, id ASC")
    fun observeAllQuestions(): Flow<List<JournalQuestionEntity>>

    @Query("SELECT * FROM journal_questions WHERE active = 1 ORDER BY sort_order ASC, id ASC")
    fun observeActiveQuestions(): Flow<List<JournalQuestionEntity>>

    @Query("SELECT * FROM journal_questions ORDER BY sort_order ASC, id ASC")
    suspend fun getAllQuestions(): List<JournalQuestionEntity>

    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM journal_questions")
    suspend fun getMaxQuestionSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertQuestion(question: JournalQuestionEntity): Long

    @Update
    suspend fun updateQuestion(question: JournalQuestionEntity)

    @Update
    suspend fun updateQuestions(questions: List<JournalQuestionEntity>)

    @Query("SELECT * FROM journal_entries WHERE local_date = :localDate LIMIT 1")
    fun observeEntryForDate(localDate: String): Flow<JournalEntryEntity?>

    @Query("SELECT * FROM journal_entries WHERE local_date = :localDate LIMIT 1")
    suspend fun getEntryForDate(localDate: String): JournalEntryEntity?

    @Query("SELECT local_date FROM journal_entries ORDER BY local_date DESC")
    fun observeLoggedDates(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEntry(entry: JournalEntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntries(entries: List<JournalEntryEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEntriesIgnore(entries: List<JournalEntryEntity>)

    @Update
    suspend fun updateEntry(entry: JournalEntryEntity)

    @Query("DELETE FROM journal_entries")
    suspend fun deleteAllEntries()

    @Query("SELECT * FROM attachments WHERE entry_id = :entryId ORDER BY id ASC")
    fun observeAttachmentsForEntry(entryId: Long): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE entry_id = :entryId ORDER BY id ASC")
    suspend fun getAttachmentsForEntry(entryId: Long): List<AttachmentEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAttachment(attachment: AttachmentEntity): Long

    @Query("SELECT * FROM attachments WHERE id = :id LIMIT 1")
    suspend fun getAttachmentById(id: Long): AttachmentEntity?

    @Query("DELETE FROM attachments WHERE id = :id")
    suspend fun deleteAttachmentById(id: Long)

    @Query("DELETE FROM attachments")
    suspend fun deleteAllAttachments()

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE (:startDate IS NULL OR local_date >= :startDate)
          AND (:endDate IS NULL OR local_date <= :endDate)
        ORDER BY local_date ASC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getEntriesPageInDateRange(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<JournalEntryEntity>
}
