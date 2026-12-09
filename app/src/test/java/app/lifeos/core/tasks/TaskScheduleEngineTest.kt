package app.lifeos.core.tasks

import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.db.entity.TaskTemplateEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskScheduleEngineTest {

    @Test
    fun planDayRollover_generatesActiveTemplatesIdempotently() {
        val t1 = TaskTemplateEntity(
            id = 1L,
            title = "Meditate 10m",
            recurrence = TaskRecurrence.DAILY,
            activeFrom = "2026-12-01",
            sortOrder = 0
        )
        val t2 = TaskTemplateEntity(
            id = 2L,
            title = "Deep Work",
            recurrence = TaskRecurrence.WEEKDAYS,
            activeFrom = "2026-12-01",
            sortOrder = 1
        )
        val archived = TaskTemplateEntity(
            id = 3L,
            title = "Old Habit",
            recurrence = TaskRecurrence.DAILY,
            activeFrom = "2026-12-01",
            sortOrder = 2,
            archived = true
        )

        // 2026-12-09 is a Wednesday
        val firstRun = TaskScheduleEngine.planDayRollover(
            targetDate = "2026-12-09",
            templates = listOf(t2, archived, t1),
            existingTargetInstances = emptyList(),
            previousOpenInstances = emptyList()
        )

        assertTrue(firstRun.instancesToUpdate.isEmpty())
        assertEquals(2, firstRun.instancesToInsert.size)
        assertEquals("Meditate 10m", firstRun.instancesToInsert[0].title)
        assertEquals("Deep Work", firstRun.instancesToInsert[1].title)

        // Second run with already-inserted instances must produce zero inserts (idempotent).
        val secondRun = TaskScheduleEngine.planDayRollover(
            targetDate = "2026-12-09",
            templates = listOf(t1, t2, archived),
            existingTargetInstances = firstRun.instancesToInsert,
            previousOpenInstances = emptyList()
        )

        assertTrue(secondRun.instancesToUpdate.isEmpty())
        assertTrue(secondRun.instancesToInsert.isEmpty())
    }

    @Test
    fun planDayRollover_respectsWeekdaysAndActiveDateWindow() {
        val weekdayTemplate = TaskTemplateEntity(
            id = 1L,
            title = "Standup",
            recurrence = TaskRecurrence.WEEKDAYS,
            activeFrom = "2026-12-01",
            activeTo = "2026-12-11"
        )
        val futureTemplate = TaskTemplateEntity(
            id = 2L,
            title = "Future Goal",
            recurrence = TaskRecurrence.DAILY,
            activeFrom = "2026-12-15"
        )

        // 2026-12-12 is a Saturday (outside weekdays and past activeTo)
        val saturdayPlan = TaskScheduleEngine.planDayRollover(
            targetDate = "2026-12-12",
            templates = listOf(weekdayTemplate, futureTemplate),
            existingTargetInstances = emptyList(),
            previousOpenInstances = emptyList()
        )
        assertTrue(saturdayPlan.instancesToInsert.isEmpty())

        // 2026-12-11 is a Friday (exact activeTo boundary)
        val fridayPlan = TaskScheduleEngine.planDayRollover(
            targetDate = "2026-12-11",
            templates = listOf(weekdayTemplate, futureTemplate),
            existingTargetInstances = emptyList(),
            previousOpenInstances = emptyList()
        )
        assertEquals(1, fridayPlan.instancesToInsert.size)
        assertEquals(1L, fridayPlan.instancesToInsert[0].templateId)
    }

    @Test
    fun planDayRollover_marksYesterdayOpenRecurringDefaultsMissedWithoutCopyingForward() {
        val template = TaskTemplateEntity(
            id = 10L,
            title = "Workout",
            recurrence = TaskRecurrence.DAILY,
            activeFrom = "2026-12-01"
        )
        val yesterdayOpenRecurring = TaskInstanceEntity(
            id = 100L,
            date = "2026-12-08",
            templateId = 10L,
            title = "Workout",
            status = TaskStatus.OPEN,
            originDate = "2026-12-08",
            carryOver = false,
            isExtra = false
        )

        val plan = TaskScheduleEngine.planDayRollover(
            targetDate = "2026-12-09",
            templates = listOf(template),
            existingTargetInstances = emptyList(),
            previousOpenInstances = listOf(yesterdayOpenRecurring)
        )

        // Yesterday's instance becomes `missed` on yesterday's date.
        assertEquals(1, plan.instancesToUpdate.size)
        val missed = plan.instancesToUpdate[0]
        assertEquals("2026-12-08", missed.date)
        assertEquals(TaskStatus.MISSED, missed.status)
        assertNull(missed.completedTs)

        // Today receives a fresh open instance from the template (not a carry-over copy).
        assertEquals(1, plan.instancesToInsert.size)
        val todayFresh = plan.instancesToInsert[0]
        assertEquals("2026-12-09", todayFresh.date)
        assertEquals("2026-12-09", todayFresh.originDate)
        assertEquals(0, todayFresh.daysOverdue)
        assertFalse(todayFresh.carryOver)
    }

    @Test
    fun planDayRollover_carriesForwardExtraAndCarryOverTasksWithOriginDateAndOverdueDays() {
        val extraFromTwoDaysAgo = TaskInstanceEntity(
            id = 200L,
            date = "2026-12-08",
            templateId = null,
            title = "Pay electricity bill",
            status = TaskStatus.OPEN,
            originDate = "2026-12-07",
            daysOverdue = 1,
            carryOver = true,
            isExtra = true
        )

        val plan = TaskScheduleEngine.planDayRollover(
            targetDate = "2026-12-09",
            templates = emptyList(),
            existingTargetInstances = emptyList(),
            previousOpenInstances = listOf(extraFromTwoDaysAgo)
        )

        assertTrue(plan.instancesToInsert.isEmpty())
        assertEquals(1, plan.instancesToUpdate.size)

        val carried = plan.instancesToUpdate[0]
        assertEquals(200L, carried.id)
        assertEquals("2026-12-09", carried.date)
        assertEquals("2026-12-07", carried.originDate)
        assertEquals(2, carried.daysOverdue)
        assertTrue(carried.carryOver)
        assertEquals(TaskStatus.OPEN, carried.status)
    }

    @Test
    fun completeTask_marksDoneOnOriginDayAndDoneLateWhenOverdue() {
        val onTime = TaskInstanceEntity(
            id = 1L,
            date = "2026-12-09",
            title = "Read 20 pages",
            status = TaskStatus.OPEN,
            originDate = "2026-12-09",
            daysOverdue = 0
        )
        val completedOnTime = TaskScheduleEngine.completeTask(
            instance = onTime,
            completedTs = 1_765_270_000_000L,
            logicalDate = "2026-12-09"
        )
        assertEquals(TaskStatus.DONE, completedOnTime.status)
        assertEquals(1_765_270_000_000L, completedOnTime.completedTs)

        val overdue = onTime.copy(
            originDate = "2026-12-07",
            daysOverdue = 2,
            carryOver = true
        )
        val completedLate = TaskScheduleEngine.completeTask(
            instance = overdue,
            completedTs = 1_765_270_500_000L,
            logicalDate = "2026-12-09"
        )
        assertEquals(TaskStatus.DONE_LATE, completedLate.status)
        assertEquals(1_765_270_500_000L, completedLate.completedTs)

        val reopened = TaskScheduleEngine.reopenTask(completedLate)
        assertEquals(TaskStatus.OPEN, reopened.status)
        assertNull(reopened.completedTs)
    }

    @Test
    fun templateEdit_preservesExistingInstanceTitleSnapshot() {
        val editedTemplate = TaskTemplateEntity(
            id = 5L,
            title = "Morning Run (5km)",
            recurrence = TaskRecurrence.DAILY,
            activeFrom = "2026-12-01"
        )
        val existingTodayInstance = TaskInstanceEntity(
            id = 50L,
            date = "2026-12-09",
            templateId = 5L,
            title = "Morning Walk",
            status = TaskStatus.DONE,
            completedTs = 1_765_260_000_000L,
            originDate = "2026-12-09"
        )

        val plan = TaskScheduleEngine.planDayRollover(
            targetDate = "2026-12-09",
            templates = listOf(editedTemplate),
            existingTargetInstances = listOf(existingTodayInstance),
            previousOpenInstances = emptyList()
        )

        // Existing instance is untouched and no duplicate is inserted.
        assertTrue(plan.instancesToUpdate.isEmpty())
        assertTrue(plan.instancesToInsert.isEmpty())
        assertEquals("Morning Walk", existingTodayInstance.title)
    }
}
