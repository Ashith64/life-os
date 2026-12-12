package app.lifeos.core.journal

import androidx.room.withTransaction
import app.lifeos.core.db.LifeOsDatabase
import app.lifeos.core.db.dao.JournalDao
import app.lifeos.core.db.dao.SyncDao
import app.lifeos.core.db.entity.AttachmentEntity
import app.lifeos.core.db.entity.JournalEntryEntity
import app.lifeos.core.db.entity.JournalQuestionEntity
import app.lifeos.core.db.entity.PendingDriveDeleteEntity
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.media.AttachmentPreviewManager
import app.lifeos.core.model.EventEnvelope
import app.lifeos.sync.SyncPlanner
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JournalRepository @Inject constructor(
    private val database: LifeOsDatabase,
    private val journalDao: JournalDao,
    private val syncDao: SyncDao,
    private val attachmentPreviewManager: AttachmentPreviewManager,
    private val dayMirrorRegenerator: DayMirrorRegenerator
) {
    private val json: Json = EventEnvelope.DefaultJson

    fun observeAllQuestions(): Flow<List<JournalQuestionEntity>> =
        journalDao.observeAllQuestions()

    fun observeActiveQuestions(): Flow<List<JournalQuestionEntity>> =
        journalDao.observeActiveQuestions()

    fun observeEntryForDate(localDate: String): Flow<JournalEntryEntity?> =
        journalDao.observeEntryForDate(localDate)

    fun observeLoggedDates(): Flow<List<String>> =
        journalDao.observeLoggedDates()

    fun observeAttachmentsForEntry(entryId: Long): Flow<List<AttachmentEntity>> =
        journalDao.observeAttachmentsForEntry(entryId)

    suspend fun getEntryForDate(localDate: String): JournalEntryEntity? =
        journalDao.getEntryForDate(localDate)

    suspend fun createQuestion(text: String): Long {
        val cleanText = text.trim()
        require(cleanText.isNotEmpty()) { "Journal question text cannot be blank" }
        val nextSortOrder = journalDao.getMaxQuestionSortOrder() + 1
        return journalDao.insertQuestion(
            JournalQuestionEntity(
                text = cleanText,
                sortOrder = nextSortOrder,
                active = true
            )
        )
    }

    suspend fun updateQuestionText(question: JournalQuestionEntity, newText: String) {
        val cleanText = newText.trim()
        require(cleanText.isNotEmpty()) { "Journal question text cannot be blank" }
        journalDao.updateQuestion(question.copy(text = cleanText))
    }

    suspend fun setQuestionActive(question: JournalQuestionEntity, active: Boolean) {
        journalDao.updateQuestion(question.copy(active = active))
    }

    suspend fun moveQuestion(questionId: Long, moveUp: Boolean) {
        database.withTransaction {
            val active = journalDao.getAllQuestions()
                .filter { it.active }
                .sortedWith(compareBy<JournalQuestionEntity>({ it.sortOrder }, { it.id }))
            val index = active.indexOfFirst { it.id == questionId }
            if (index == -1) return@withTransaction

            val targetIndex = if (moveUp) index - 1 else index + 1
            if (targetIndex !in active.indices) return@withTransaction

            val reordered = active.toMutableList()
            val item = reordered.removeAt(index)
            reordered.add(targetIndex, item)

            val updated = reordered.mapIndexed { idx, q -> q.copy(sortOrder = idx) }
            journalDao.updateQuestions(updated)
        }
    }

    suspend fun reorderQuestions(orderedIds: List<Long>) {
        if (orderedIds.isEmpty()) return
        database.withTransaction {
            val active = journalDao.getAllQuestions().filter { it.active }
            val byId = active.associateBy { it.id }
            val ordered = orderedIds.mapNotNull { byId[it] }
            val remaining = active.filter { it.id !in orderedIds }
            val combined = ordered + remaining
            val updated = combined.mapIndexed { idx, q -> q.copy(sortOrder = idx) }
            if (updated.isNotEmpty()) {
                journalDao.updateQuestions(updated)
            }
        }
    }

    /**
     * Ensures a `journal_entries` row exists for [localDate] so attachments can be linked
     * before the user taps Save on their text answers.
     */
    suspend fun ensureEntryForDate(localDate: String): Long {
        return database.withTransaction {
            val existing = journalDao.getEntryForDate(localDate)
            if (existing != null) {
                existing.id
            } else {
                journalDao.insertEntry(
                    JournalEntryEntity(
                        localDate = localDate,
                        answers = "{}",
                        freeText = "",
                        mood = null
                    )
                )
            }
        }
    }

    /**
     * Deletes the attachment record from Room, queues any backed-up remote file in
     * `pending_drive_deletes`, removes its file in `filesDir/LifeLog/` and any decrypted
     * preview cache file, and regenerates the day mirror if [localDate] is given.
     */
    suspend fun deleteAttachment(attachment: AttachmentEntity, localDate: String? = null) {
        val normalizedPath = SyncPlanner.normalizePath(attachment.relativePath)
        database.withTransaction {
            journalDao.deleteAttachmentById(attachment.id)
            val syncState = syncDao.getSyncStateByPath(normalizedPath)
            val driveFileId = syncState?.driveFileId?.takeIf { it.isNotBlank() }
            if (driveFileId != null) {
                syncDao.enqueueDelete(
                    PendingDriveDeleteEntity(
                        driveFileId = driveFileId,
                        queuedTs = System.currentTimeMillis()
                    )
                )
            }
            if (syncState != null) {
                syncDao.deleteSyncStateByPath(normalizedPath)
            }
        }
        attachmentPreviewManager.deleteAttachmentFiles(attachment)
        if (!localDate.isNullOrBlank()) {
            dayMirrorRegenerator.regenerateDay(localDate)
        }
    }

    /**
     * Inserts or updates the journal entry for [localDate] while preserving its primary key `id`
     * so `attachments` foreign keys are never cascade-deleted on update.
     *
     * Also preserves any previously saved answer snapshots for deactivated questions.
     */
    suspend fun saveEntry(
        localDate: String,
        activeQuestionAnswers: Map<Long, Pair<String, String>>,
        freeText: String,
        mood: Int?
    ): Long {
        mood?.let { require(it in 1..5) { "mood must be in 1..5" } }

        return database.withTransaction {
            val existing = journalDao.getEntryForDate(localDate)
            val existingSnapshots = existing?.let {
                JournalAnswerCodec.decode(it.answers, json)
            }.orEmpty()

            val mergedSnapshots = existingSnapshots.toMutableMap()
            for ((questionId, textAndAnswer) in activeQuestionAnswers) {
                val key = questionId.toString()
                val (currentQuestionText, rawAnswer) = textAndAnswer
                val trimmedAnswer = rawAnswer.trim()

                if (trimmedAnswer.isEmpty()) {
                    mergedSnapshots.remove(key)
                } else {
                    // Keep historical questionText snapshot if this question was already answered on this day,
                    // otherwise snapshot the current question text.
                    val questionTextSnapshot = existingSnapshots[key]?.questionText
                        ?: currentQuestionText
                    mergedSnapshots[key] = JournalAnswerSnapshot(
                        questionText = questionTextSnapshot,
                        answer = trimmedAnswer
                    )
                }
            }

            val encodedAnswers = JournalAnswerCodec.encode(mergedSnapshots, json)
            val trimmedFreeText = freeText.trim()

            if (existing != null) {
                journalDao.updateEntry(
                    existing.copy(
                        answers = encodedAnswers,
                        freeText = trimmedFreeText,
                        mood = mood
                    )
                )
                existing.id
            } else {
                journalDao.insertEntry(
                    JournalEntryEntity(
                        localDate = localDate,
                        answers = encodedAnswers,
                        freeText = trimmedFreeText,
                        mood = mood
                    )
                )
            }
        }
    }
}
