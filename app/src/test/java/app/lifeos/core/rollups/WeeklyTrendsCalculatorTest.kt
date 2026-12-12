package app.lifeos.core.rollups

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeeklyTrendsCalculatorTest {

    @Test
    fun fewerThanThreeDaysOfData_returnsNotEnoughDataYet() {
        for (count in listOf(0, 1, 2)) {
            val rollups = (1..count).map { day ->
                sampleRollup(
                    date = "2026-12-0$day",
                    sleepDurationMs = 7L * 3_600_000L,
                    appForegroundMs = 180L * 60_000L,
                    tasksDone = 3,
                    tasksOpen = 1,
                    avgMood = 4.0,
                    avgEnergy = 3.5,
                    avgStress = 2.0
                )
            }

            val report = WeeklyTrendsCalculator.compute(
                currentWindowRollups = rollups,
                windowDays = 7
            )

            assertFalse("Expected hasEnoughData=false for count=$count", report.sleepDuration.hasEnoughData)
            assertEquals(WeeklyTrendsCalculator.NOT_ENOUGH_DATA_LABEL, report.sleepDuration.formattedValue)
            assertEquals(count, report.sleepDuration.sampleDays)
            assertNull(report.sleepDuration.deltaText)

            assertFalse(report.screenTime.hasEnoughData)
            assertEquals(WeeklyTrendsCalculator.NOT_ENOUGH_DATA_LABEL, report.screenTime.formattedValue)

            assertFalse(report.taskCompletion.hasEnoughData)
            assertEquals(WeeklyTrendsCalculator.NOT_ENOUGH_DATA_LABEL, report.taskCompletion.formattedValue)

            assertFalse(report.mood.hasEnoughData)
            assertEquals(WeeklyTrendsCalculator.NOT_ENOUGH_DATA_LABEL, report.mood.formattedValue)

            assertFalse(report.energy.hasEnoughData)
            assertEquals(WeeklyTrendsCalculator.NOT_ENOUGH_DATA_LABEL, report.energy.formattedValue)

            assertFalse(report.stress.hasEnoughData)
            assertEquals(WeeklyTrendsCalculator.NOT_ENOUGH_DATA_LABEL, report.stress.formattedValue)
        }
    }

    @Test
    fun threeOrMoreDays_computesAveragesAndDeltasVsPreviousWindow() {
        val previousWindow = listOf(
            sampleRollup(
                date = "2026-11-29",
                sleepDurationMs = 7L * 3_600_000L,
                appForegroundMs = 200L * 60_000L,
                tasksDone = 2,
                tasksOpen = 2,
                avgMood = 3.0,
                avgEnergy = 3.0,
                avgStress = 3.0
            ),
            sampleRollup(
                date = "2026-11-30",
                sleepDurationMs = 7L * 3_600_000L,
                appForegroundMs = 200L * 60_000L,
                tasksDone = 2,
                tasksOpen = 2,
                avgMood = 3.0,
                avgEnergy = 3.0,
                avgStress = 3.0
            ),
            sampleRollup(
                date = "2026-12-01",
                sleepDurationMs = 7L * 3_600_000L,
                appForegroundMs = 200L * 60_000L,
                tasksDone = 2,
                tasksOpen = 2,
                avgMood = 3.0,
                avgEnergy = 3.0,
                avgStress = 3.0
            )
        )

        val currentWindow = listOf(
            sampleRollup(
                date = "2026-12-08",
                sleepDurationMs = 8L * 3_600_000L,
                appForegroundMs = 150L * 60_000L,
                tasksDone = 4,
                tasksOpen = 0,
                avgMood = 4.5,
                avgEnergy = 4.0,
                avgStress = 2.0
            ),
            sampleRollup(
                date = "2026-12-06",
                sleepDurationMs = 7L * 3_600_000L,
                appForegroundMs = 120L * 60_000L,
                tasksDone = 3,
                tasksDoneLate = 1,
                tasksMissed = 1,
                avgMood = 3.5,
                avgEnergy = 3.5,
                avgStress = 2.5
            ),
            sampleRollup(
                date = "2026-12-07",
                sleepDurationMs = 7L * 3_600_000L + 30L * 60_000L,
                appForegroundMs = 180L * 60_000L,
                tasksDone = 3,
                tasksOpen = 2,
                avgMood = 4.0,
                avgEnergy = 4.5,
                avgStress = 1.5
            )
        )

        val report = WeeklyTrendsCalculator.compute(
            currentWindowRollups = currentWindow,
            previousWindowRollups = previousWindow,
            windowDays = 7
        )

        assertTrue(report.sleepDuration.hasEnoughData)
        assertEquals("7h 30m", report.sleepDuration.formattedValue)
        assertEquals("+30m", report.sleepDuration.deltaText)
        assertEquals(3, report.sleepDuration.sampleDays)

        assertTrue(report.screenTime.hasEnoughData)
        assertEquals("2h 30m", report.screenTime.formattedValue)
        assertEquals("-50m", report.screenTime.deltaText)

        assertTrue(report.taskCompletion.hasEnoughData)
        assertEquals("80%", report.taskCompletion.formattedValue)
        assertEquals("+30%", report.taskCompletion.deltaText)

        assertTrue(report.mood.hasEnoughData)
        assertEquals("4.0 / 5", report.mood.formattedValue)
        assertEquals("+1.0", report.mood.deltaText)

        assertTrue(report.energy.hasEnoughData)
        assertEquals("4.0 / 5", report.energy.formattedValue)
        assertEquals("+1.0", report.energy.deltaText)

        assertTrue(report.stress.hasEnoughData)
        assertEquals("2.0 / 5", report.stress.formattedValue)
        assertEquals("-1.0", report.stress.deltaText)

        assertEquals(
            listOf("2026-12-06", "2026-12-07", "2026-12-08"),
            report.dailyPoints.map { it.localDate }
        )
        assertEquals(7.0f, report.dailyPoints[0].sleepHours, 0.001f)
        assertEquals(120, report.dailyPoints[0].screenMinutes)
        assertEquals(80.0f, report.dailyPoints[0].tasksCompletionPct, 0.001f)
    }

    @Test
    fun mixedMetricAvailability_computesMetricsWithThreeDaysAndGuardsSparseOnes() {
        val rollups = listOf(
            sampleRollup(date = "2026-12-04", sleepDurationMs = 7L * 3_600_000L, appForegroundMs = 120L * 60_000L),
            sampleRollup(date = "2026-12-05", sleepDurationMs = 8L * 3_600_000L, appForegroundMs = 140L * 60_000L),
            sampleRollup(date = "2026-12-06", sleepDurationMs = null, appForegroundMs = 160L * 60_000L),
            sampleRollup(date = "2026-12-07", sleepDurationMs = null, appForegroundMs = 180L * 60_000L),
            sampleRollup(date = "2026-12-08", sleepDurationMs = null, appForegroundMs = 200L * 60_000L)
        )

        val report = WeeklyTrendsCalculator.compute(
            currentWindowRollups = rollups,
            previousWindowRollups = listOf(
                sampleRollup(date = "2026-12-01", appForegroundMs = 100L * 60_000L)
            )
        )

        assertTrue(report.screenTime.hasEnoughData)
        assertEquals(5, report.screenTime.sampleDays)
        assertEquals("2h 40m", report.screenTime.formattedValue)
        assertNull(report.screenTime.deltaText)

        assertFalse(report.sleepDuration.hasEnoughData)
        assertEquals(2, report.sleepDuration.sampleDays)
        assertEquals(WeeklyTrendsCalculator.NOT_ENOUGH_DATA_LABEL, report.sleepDuration.formattedValue)
        assertNull(report.sleepDuration.deltaText)
    }

    @Test
    fun monthlyWindow_computesAvgStepsAndPatternInsights() {
        val rollups = listOf(
            sampleRollup(
                date = "2026-12-01",
                sleepDurationMs = 8L * 3_600_000L,
                tasksDone = 4,
                tasksOpen = 0,
                stepCount = 8_000
            ),
            sampleRollup(
                date = "2026-12-02",
                sleepDurationMs = 7L * 3_600_000L + 1_800_000L,
                tasksDone = 3,
                tasksOpen = 1,
                stepCount = 7_500
            ),
            sampleRollup(
                date = "2026-12-03",
                sleepDurationMs = 5L * 3_600_000L,
                tasksDone = 1,
                tasksOpen = 3,
                stepCount = 6_500
            )
        )

        val report = WeeklyTrendsCalculator.compute(
            currentWindowRollups = rollups,
            windowDays = 30
        )

        assertTrue(report.avgSteps.hasEnoughData)
        assertEquals("7,333", report.avgSteps.formattedValue)
        assertTrue(report.insights.isNotEmpty())
        assertTrue(report.insights.any { it.title.contains("task focus") })
        assertTrue(report.insights.any { it.title.contains("3-day cadence") })
    }

    private fun sampleRollup(
        date: String,
        sleepDurationMs: Long? = null,
        appForegroundMs: Long = 0L,
        screenOnMs: Long = 0L,
        tasksDone: Int = 0,
        tasksDoneLate: Int = 0,
        tasksMissed: Int = 0,
        tasksOpen: Int = 0,
        stepCount: Int = 0,
        avgMood: Double? = null,
        avgEnergy: Double? = null,
        avgStress: Double? = null
    ): DailyRollupMetrics = DailyRollupMetrics(
        localDate = date,
        computedAtUtc = 1_765_260_000_000L,
        totalScreenOnMs = screenOnMs,
        totalAppForegroundMs = appForegroundMs,
        tasksDone = tasksDone,
        tasksDoneLate = tasksDoneLate,
        tasksMissed = tasksMissed,
        tasksOpen = tasksOpen,
        avgMood = avgMood,
        avgEnergy = avgEnergy,
        avgStress = avgStress,
        sleepDurationMs = sleepDurationMs,
        stepCount = stepCount
    )
}
