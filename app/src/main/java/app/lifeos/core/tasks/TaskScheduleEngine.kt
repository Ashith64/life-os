package app.lifeos.core.tasks

import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.db.entity.TaskTemplateEntity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

object TaskRecurrence {
    const val DAILY = "daily"
    const val WEEKDAYS = "weekdays"
}

object TaskStatus {
    const val OPEN = "open"
    const val DONE = "done"
    const val MISSED = "missed"
    const val DONE_LATE = "done_late"
}

data class TaskRolloverPlan(
    val instancesToUpdate: List<TaskInstanceEntity>,
    val instancesToInsert: List<TaskInstanceEntity>
)

/**
 * Pure Kotlin daily task generation and carry-over rules matching docs/DATA_SCHEMA.md Section 6.
 */
object TaskScheduleEngine {

    fun planDayRollover(
        targetDate: String,
        templates: List<TaskTemplateEntity>,
        existingTargetInstances: List<TaskInstanceEntity>,
        previousOpenInstances: List<TaskInstanceEntity>
    ): TaskRolloverPlan {
        val targetLocalDate = LocalDate.parse(targetDate)
        val updates = mutableListOf<TaskInstanceEntity>()
        val inserts = mutableListOf<TaskInstanceEntity>()

        val existingTargetIds = existingTargetInstances.mapTo(mutableSetOf()) { it.id }

        // 1. Handle open tasks from previous logical days (date < targetDate).
        for (instance in previousOpenInstances) {
            if (instance.status != TaskStatus.OPEN || instance.date >= targetDate) {
                continue
            }

            val isRecurringDefault = instance.templateId != null && !instance.isExtra && !instance.carryOver
            if (isRecurringDefault) {
                // Missed recurring defaults stay `missed` on their own day and are never copied onto today.
                updates.add(
                    instance.copy(
                        status = TaskStatus.MISSED,
                        completedTs = null
                    )
                )
            } else {
                // One-off, extra, and carry_over-flagged tasks move forward as one task.
                if (instance.id !in existingTargetIds) {
                    val originLocalDate = LocalDate.parse(instance.originDate)
                    val overdueDays = ChronoUnit.DAYS.between(originLocalDate, targetLocalDate)
                        .toInt()
                        .coerceAtLeast(0)
                    updates.add(
                        instance.copy(
                            date = targetDate,
                            carryOver = true,
                            daysOverdue = overdueDays
                        )
                    )
                }
            }
        }

        // 2. Idempotently generate today's instances from active templates.
        val existingTemplateIdsForTarget = existingTargetInstances
            .mapNotNull { it.templateId }
            .toMutableSet()

        // Also include any template-backed carry-over tasks moved onto targetDate above.
        updates.filter { it.date == targetDate }
            .mapNotNullTo(existingTemplateIdsForTarget) { it.templateId }

        val eligibleTemplates = templates
            .filter { template ->
                !template.archived &&
                    isTemplateActiveOn(template, targetDate, targetLocalDate.dayOfWeek) &&
                    template.id !in existingTemplateIdsForTarget
            }
            .sortedWith(compareBy<TaskTemplateEntity>({ it.sortOrder }, { it.id }))

        for (template in eligibleTemplates) {
            inserts.add(
                TaskInstanceEntity(
                    date = targetDate,
                    templateId = template.id,
                    title = template.title,
                    status = TaskStatus.OPEN,
                    completedTs = null,
                    originDate = targetDate,
                    daysOverdue = 0,
                    carryOver = false,
                    isExtra = false
                )
            )
            existingTemplateIdsForTarget.add(template.id)
        }

        return TaskRolloverPlan(
            instancesToUpdate = updates,
            instancesToInsert = inserts
        )
    }

    fun isTemplateActiveOn(
        template: TaskTemplateEntity,
        targetDate: String,
        dayOfWeek: DayOfWeek = LocalDate.parse(targetDate).dayOfWeek
    ): Boolean {
        if (targetDate < template.activeFrom) return false
        if (template.activeTo != null && targetDate > template.activeTo) return false

        return when (template.recurrence) {
            TaskRecurrence.DAILY -> true
            TaskRecurrence.WEEKDAYS -> dayOfWeek != DayOfWeek.SATURDAY && dayOfWeek != DayOfWeek.SUNDAY
            else -> false
        }
    }

    fun completeTask(
        instance: TaskInstanceEntity,
        completedTs: Long,
        logicalDate: String
    ): TaskInstanceEntity {
        val isLate = logicalDate > instance.originDate || instance.daysOverdue > 0
        return instance.copy(
            status = if (isLate) TaskStatus.DONE_LATE else TaskStatus.DONE,
            completedTs = completedTs
        )
    }

    fun reopenTask(instance: TaskInstanceEntity): TaskInstanceEntity =
        instance.copy(
            status = TaskStatus.OPEN,
            completedTs = null
        )
}
