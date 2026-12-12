package app.lifeos.core.tasks

import androidx.room.withTransaction
import app.lifeos.core.db.LifeOsDatabase
import app.lifeos.core.db.dao.TaskDao
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.db.entity.TaskTemplateEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TaskRepository @Inject constructor(
    private val database: LifeOsDatabase,
    private val taskDao: TaskDao
) {

    fun observeAllTemplates(): Flow<List<TaskTemplateEntity>> = taskDao.observeAllTemplates()

    fun observeInstancesForDate(date: String): Flow<List<TaskInstanceEntity>> =
        taskDao.observeInstancesForDate(date)

    fun observeMissedForDate(date: String): Flow<List<TaskInstanceEntity>> =
        taskDao.observeMissedForDate(date)

    /**
     * Runs idempotent daily task generation and yesterday rollover in a single Room transaction.
     */
    suspend fun ensureDayGenerated(targetDate: String) {
        database.withTransaction {
            val templates = taskDao.getAllTemplates()
            val existingForTarget = taskDao.getInstancesForDate(targetDate)
            val openBeforeTarget = taskDao.getOpenInstancesBefore(targetDate)

            val plan = TaskScheduleEngine.planDayRollover(
                targetDate = targetDate,
                templates = templates,
                existingTargetInstances = existingForTarget,
                previousOpenInstances = openBeforeTarget
            )

            if (plan.instancesToUpdate.isNotEmpty()) {
                taskDao.updateInstances(plan.instancesToUpdate)
            }
            if (plan.instancesToInsert.isNotEmpty()) {
                taskDao.insertInstances(plan.instancesToInsert)
            }
        }
    }

    suspend fun getTemplateById(id: Long): TaskTemplateEntity? =
        taskDao.getTemplateById(id)

    suspend fun createTemplate(
        title: String,
        recurrence: String,
        activeFrom: String,
        activeTo: String? = null,
        reminderEnabled: Boolean = false,
        reminderHour: Int = 8,
        reminderMinute: Int = 0
    ): Long {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "Task template title cannot be blank" }
        val nextSortOrder = taskDao.getMaxTemplateSortOrder() + 1
        return taskDao.insertTemplate(
            TaskTemplateEntity(
                title = cleanTitle,
                recurrence = recurrence,
                activeFrom = activeFrom,
                activeTo = activeTo?.trim()?.ifEmpty { null },
                sortOrder = nextSortOrder,
                archived = false,
                reminderEnabled = reminderEnabled,
                reminderHour = reminderHour.coerceIn(0, 23),
                reminderMinute = reminderMinute.coerceIn(0, 59)
            )
        )
    }

    suspend fun updateTemplate(template: TaskTemplateEntity) {
        val cleanTitle = template.title.trim()
        require(cleanTitle.isNotEmpty()) { "Task template title cannot be blank" }
        taskDao.updateTemplate(
            template.copy(
                title = cleanTitle,
                activeTo = template.activeTo?.trim()?.ifEmpty { null },
                reminderHour = template.reminderHour.coerceIn(0, 23),
                reminderMinute = template.reminderMinute.coerceIn(0, 59)
            )
        )
    }

    suspend fun setTemplateArchived(template: TaskTemplateEntity, archived: Boolean) {
        taskDao.updateTemplate(template.copy(archived = archived))
    }

    suspend fun reorderTemplates(orderedIds: List<Long>) {
        if (orderedIds.isEmpty()) return
        database.withTransaction {
            val active = taskDao.getAllTemplates().filter { !it.archived }
            val byId = active.associateBy { it.id }
            val ordered = orderedIds.mapNotNull { byId[it] }
            val remaining = active.filter { it.id !in orderedIds }
            val combined = ordered + remaining
            val updated = combined.mapIndexed { idx, tpl -> tpl.copy(sortOrder = idx) }
            if (updated.isNotEmpty()) {
                taskDao.updateTemplates(updated)
            }
        }
    }

    suspend fun moveTemplate(templateId: Long, moveUp: Boolean) {
        database.withTransaction {
            val active = taskDao.getAllTemplates()
                .filter { !it.archived }
                .sortedWith(compareBy<TaskTemplateEntity>({ it.sortOrder }, { it.id }))
            val index = active.indexOfFirst { it.id == templateId }
            if (index == -1) return@withTransaction

            val targetIndex = if (moveUp) index - 1 else index + 1
            if (targetIndex !in active.indices) return@withTransaction

            val reordered = active.toMutableList()
            val item = reordered.removeAt(index)
            reordered.add(targetIndex, item)

            val updated = reordered.mapIndexed { idx, tpl -> tpl.copy(sortOrder = idx) }
            taskDao.updateTemplates(updated)
        }
    }

    suspend fun addExtraTask(
        title: String,
        logicalDate: String,
        carryOver: Boolean = true
    ): Long {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "Extra task title cannot be blank" }
        return taskDao.insertInstance(
            TaskInstanceEntity(
                date = logicalDate,
                templateId = null,
                title = cleanTitle,
                status = TaskStatus.OPEN,
                completedTs = null,
                originDate = logicalDate,
                daysOverdue = 0,
                carryOver = carryOver,
                isExtra = true
            )
        )
    }

    suspend fun toggleTaskCompletion(
        instance: TaskInstanceEntity,
        completedTs: Long,
        logicalDate: String
    ) {
        val updated = if (instance.status == TaskStatus.OPEN) {
            TaskScheduleEngine.completeTask(instance, completedTs, logicalDate)
        } else {
            TaskScheduleEngine.reopenTask(instance)
        }
        taskDao.updateInstance(updated)
    }

    suspend fun deleteInstance(id: Long) {
        taskDao.deleteInstanceById(id)
    }
}
