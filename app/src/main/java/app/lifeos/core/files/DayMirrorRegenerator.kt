package app.lifeos.core.files

import android.content.Context
import app.lifeos.core.db.dao.DailyRollupDao
import app.lifeos.core.db.dao.EventDao
import app.lifeos.core.db.dao.JournalDao
import app.lifeos.core.db.dao.SleepNightDao
import app.lifeos.core.db.dao.TaskDao
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.journal.DayJournalDocument
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.toEnvelope
import app.lifeos.core.sleep.DaySleepDocument
import app.lifeos.security.StorageCipher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class DayTaskItemDto(
    @SerialName("id") val id: Long,
    @SerialName("date") val date: String,
    @SerialName("template_id") val templateId: Long? = null,
    @SerialName("title") val title: String,
    @SerialName("status") val status: String,
    @SerialName("completed_ts") val completedTs: Long? = null,
    @SerialName("origin_date") val originDate: String,
    @SerialName("days_overdue") val daysOverdue: Int = 0,
    @SerialName("carry_over") val carryOver: Boolean = false,
    @SerialName("is_extra") val isExtra: Boolean = false
)

@Serializable
data class DayTasksDocument(
    @SerialName("schema_version") val schemaVersion: Int = EventEnvelope.CURRENT_SCHEMA_VERSION,
    @SerialName("local_date") val localDate: String,
    @SerialName("tasks") val tasks: List<DayTaskItemDto>
) {
    companion object {
        fun fromEntities(localDate: String, entities: List<TaskInstanceEntity>): DayTasksDocument {
            val sorted = entities
                .sortedWith(compareBy<TaskInstanceEntity>({ it.isExtra }, { it.id }))
                .map { entity ->
                    DayTaskItemDto(
                        id = entity.id,
                        date = entity.date,
                        templateId = entity.templateId,
                        title = entity.title,
                        status = entity.status,
                        completedTs = entity.completedTs,
                        originDate = entity.originDate,
                        daysOverdue = entity.daysOverdue,
                        carryOver = entity.carryOver,
                        isExtra = entity.isExtra
                    )
                }
            return DayTasksDocument(
                schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                localDate = localDate,
                tasks = sorted
            )
        }
    }
}

@Singleton
class DayMirrorRegenerator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val eventDao: EventDao,
    private val taskDao: TaskDao,
    private val journalDao: JournalDao,
    private val sleepNightDao: SleepNightDao,
    private val dailyRollupDao: DailyRollupDao,
    private val cipher: StorageCipher
) {
    private val json: Json = EventEnvelope.DefaultJson
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    suspend fun regenerateDay(localDate: String): List<WrittenDayFile> = withContext(ioDispatcher) {
        val events = eventDao.getByDate(localDate).map { it.toEnvelope(json) }
        val tasks = taskDao.getInstancesForDate(localDate)
        val journalEntry = journalDao.getEntryForDate(localDate)
        val sleepNights = sleepNightDao.getNightsForDate(localDate)
        val rollupJson = dailyRollupDao.getRollup(localDate)?.metrics

        val tasksJson = if (tasks.isEmpty()) {
            null
        } else {
            json.encodeToString(DayTasksDocument.fromEntities(localDate, tasks))
        }

        val journalJson = if (journalEntry == null) {
            null
        } else {
            val attachments = journalDao.getAttachmentsForEntry(journalEntry.id)
            val doc = DayJournalDocument.fromEntity(journalEntry, attachments, json)
            json.encodeToString(doc)
        }

        val sleepJson = if (sleepNights.isEmpty()) {
            null
        } else {
            json.encodeToString(DaySleepDocument.fromEntities(localDate, sleepNights))
        }

        val rootDir = File(context.filesDir, ROOT_DIR_NAME)
        val writer = DayFileWriter(rootDir = rootDir, cipher = cipher, json = json)

        writer.writeDay(
            DaySnapshot(
                localDate = localDate,
                events = events,
                tasksJson = tasksJson,
                journalJson = journalJson,
                sleepJson = sleepJson,
                rollupJson = rollupJson
            )
        )
    }

    companion object {
        const val ROOT_DIR_NAME = "LifeLog"
    }
}
