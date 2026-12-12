package app.lifeos.core.rollups

import app.lifeos.ui.today.TrendMetricSummary
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class TrendInsightTone {
    CYAN,
    EMERALD,
    AMBER
}

data class TrendInsight(
    val title: String,
    val detail: String,
    val tone: TrendInsightTone
)

data class DailyTrendPoint(
    val localDate: String,
    val sleepHours: Float,
    val screenMinutes: Int,
    val tasksCompletionPct: Float,
    val avgMood: Float?
)

data class WeeklyTrendsReport(
    val windowDays: Int,
    val sleepDuration: TrendMetricSummary,
    val screenTime: TrendMetricSummary,
    val taskCompletion: TrendMetricSummary,
    val mood: TrendMetricSummary,
    val energy: TrendMetricSummary,
    val stress: TrendMetricSummary,
    val dailyPoints: List<DailyTrendPoint>,
    val avgSteps: TrendMetricSummary = TrendMetricSummary(WeeklyTrendsCalculator.NOT_ENOUGH_DATA_LABEL),
    val insights: List<TrendInsight> = emptyList(),
    val taskStreakDays: Int = 0,
    val tasksCompletedTotal: Int = 0,
    val tasksOnTimePct: Int = 0
)

/**
 * Pure Kotlin trends aggregator operating strictly on [DailyRollupMetrics] rows.
 * Enforces a minimum of [MIN_DAYS_FOR_AVERAGE] days with recorded data before reporting
 * a numeric window average; otherwise emits [NOT_ENOUGH_DATA_LABEL].
 */
object WeeklyTrendsCalculator {

    const val MIN_DAYS_FOR_AVERAGE = 3
    const val NOT_ENOUGH_DATA_LABEL = "not enough data yet"

    fun compute(
        currentWindowRollups: List<DailyRollupMetrics>,
        previousWindowRollups: List<DailyRollupMetrics> = emptyList(),
        windowDays: Int = 7
    ): WeeklyTrendsReport {
        val sortedCurrent = currentWindowRollups
            .associateBy { it.localDate }
            .values
            .sortedBy { it.localDate }

        val sortedPrevious = previousWindowRollups
            .associateBy { it.localDate }
            .values
            .sortedBy { it.localDate }

        val sleepDuration = computeDurationTrend(
            currentValues = sortedCurrent.mapNotNull { m ->
                m.sleepDurationMs?.takeIf { it > 0L }
            },
            previousValues = sortedPrevious.mapNotNull { m ->
                m.sleepDurationMs?.takeIf { it > 0L }
            }
        )

        val screenTime = computeDurationTrend(
            currentValues = sortedCurrent.mapNotNull { effectiveScreenMs(it) },
            previousValues = sortedPrevious.mapNotNull { effectiveScreenMs(it) }
        )

        val taskCompletion = computePercentageTrend(
            currentRates = sortedCurrent.mapNotNull { taskCompletionRatePct(it) },
            previousRates = sortedPrevious.mapNotNull { taskCompletionRatePct(it) }
        )

        val mood = computeScaleTrend(
            currentValues = sortedCurrent.mapNotNull { it.avgMood },
            previousValues = sortedPrevious.mapNotNull { it.avgMood }
        )

        val energy = computeScaleTrend(
            currentValues = sortedCurrent.mapNotNull { it.avgEnergy },
            previousValues = sortedPrevious.mapNotNull { it.avgEnergy }
        )

        val stress = computeScaleTrend(
            currentValues = sortedCurrent.mapNotNull { it.avgStress },
            previousValues = sortedPrevious.mapNotNull { it.avgStress }
        )

        val avgSteps = computeStepsTrend(
            currentValues = sortedCurrent.mapNotNull { m -> m.stepCount.takeIf { it > 0 } },
            previousValues = sortedPrevious.mapNotNull { m -> m.stepCount.takeIf { it > 0 } }
        )

        val insights = computeInsights(sortedCurrent, windowDays)
        val totalOnTime = sortedCurrent.sumOf { it.tasksDone }
        val totalLate = sortedCurrent.sumOf { it.tasksDoneLate }
        val totalCompleted = totalOnTime + totalLate
        val onTimePct = if (totalCompleted > 0) {
            ((totalOnTime.toDouble() / totalCompleted.toDouble()) * 100.0).roundToInt()
        } else 0
        val taskStreak = computeTaskStreak(sortedCurrent)

        val dailyPoints = sortedCurrent.map { metrics ->
            val sleepHrs = (metrics.sleepDurationMs ?: 0L).coerceAtLeast(0L) / 3_600_000f
            val screenMins = ((effectiveScreenMs(metrics) ?: 0L) / 60_000L).toInt()
            val taskPct = taskCompletionRatePct(metrics)?.toFloat() ?: 0f

            DailyTrendPoint(
                localDate = metrics.localDate,
                sleepHours = sleepHrs,
                screenMinutes = screenMins,
                tasksCompletionPct = taskPct,
                avgMood = metrics.avgMood?.toFloat()
            )
        }

        return WeeklyTrendsReport(
            windowDays = windowDays,
            sleepDuration = sleepDuration,
            screenTime = screenTime,
            taskCompletion = taskCompletion,
            mood = mood,
            energy = energy,
            stress = stress,
            dailyPoints = dailyPoints,
            avgSteps = avgSteps,
            insights = insights,
            taskStreakDays = taskStreak,
            tasksCompletedTotal = totalCompleted,
            tasksOnTimePct = onTimePct
        )
    }

    private fun computeTaskStreak(sortedRollups: List<DailyRollupMetrics>): Int {
        if (sortedRollups.isEmpty()) return 0
        var streak = 0
        for (i in sortedRollups.lastIndex downTo 0) {
            val m = sortedRollups[i]
            val completed = m.tasksDone + m.tasksDoneLate
            if (completed > 0) {
                streak += 1
            } else if (i < sortedRollups.lastIndex) {
                break
            }
        }
        return streak
    }

    private fun computeStepsTrend(
        currentValues: List<Int>,
        previousValues: List<Int>
    ): TrendMetricSummary {
        if (currentValues.size < MIN_DAYS_FOR_AVERAGE) {
            return TrendMetricSummary(
                formattedValue = NOT_ENOUGH_DATA_LABEL,
                deltaText = null,
                sampleDays = currentValues.size,
                hasEnoughData = false
            )
        }

        val currentAvg = currentValues.average().roundToInt()
        val deltaText = if (previousValues.size >= MIN_DAYS_FOR_AVERAGE) {
            val prevAvg = previousValues.average().roundToInt().coerceAtLeast(1)
            val pctDiff = (((currentAvg - prevAvg).toDouble() / prevAvg.toDouble()) * 100.0).roundToInt()
            if (pctDiff == 0) "0%" else String.format(Locale.US, "%+d%%", pctDiff)
        } else {
            null
        }

        return TrendMetricSummary(
            formattedValue = NumberFormat.getIntegerInstance(Locale.US).format(currentAvg),
            deltaText = deltaText,
            sampleDays = currentValues.size,
            hasEnoughData = true
        )
    }

    private fun computeInsights(
        sortedRollups: List<DailyRollupMetrics>,
        windowDays: Int
    ): List<TrendInsight> {
        if (sortedRollups.isEmpty()) return emptyList()
        val insights = mutableListOf<TrendInsight>()

        val sleepWithTasks = sortedRollups.mapNotNull { m ->
            val sleepMs = m.sleepDurationMs?.takeIf { it > 0L } ?: return@mapNotNull null
            val taskRate = taskCompletionRatePct(m) ?: return@mapNotNull null
            sleepMs to taskRate
        }
        val wellRested = sleepWithTasks.filter { it.first >= 7L * 3_600_000L }
        val shortSleep = sleepWithTasks.filter { it.first < 7L * 3_600_000L }
        if (wellRested.isNotEmpty() && shortSleep.isNotEmpty()) {
            val diff = (wellRested.map { it.second }.average() - shortSleep.map { it.second }.average()).roundToInt()
            if (diff > 0) {
                insights += TrendInsight(
                    title = "+$diff% task focus",
                    detail = "on days with 7h+ sleep",
                    tone = TrendInsightTone.CYAN
                )
            }
        }
        if (insights.isEmpty()) {
            val sleepDays = sortedRollups.filter { (it.sleepDurationMs ?: 0L) > 0L }
            if (sleepDays.isNotEmpty()) {
                val goalNights = sleepDays.count { (it.sleepDurationMs ?: 0L) >= 7L * 3_600_000L }
                insights += TrendInsight(
                    title = "$goalNights/${sleepDays.size} restful nights",
                    detail = "reached 7h+ sleep in ${windowDays}d",
                    tone = TrendInsightTone.CYAN
                )
            }
        }

        val activeDates = sortedRollups
            .filter {
                (effectiveScreenMs(it) ?: 0L) > 0L ||
                    it.stepCount > 0 ||
                    (it.sleepDurationMs ?: 0L) > 0L ||
                    it.tasksDone > 0 ||
                    it.checkInCount > 0
            }
            .mapNotNull { runCatching { LocalDate.parse(it.localDate) }.getOrNull() }
            .distinct()
            .sorted()

        var streak = 0
        if (activeDates.isNotEmpty()) {
            streak = 1
            for (i in activeDates.lastIndex downTo 1) {
                if (activeDates[i].minusDays(1L) == activeDates[i - 1]) {
                    streak += 1
                } else {
                    break
                }
            }
        }

        if (streak > 0) {
            insights += TrendInsight(
                title = "$streak-day cadence",
                detail = "active lifelogging streak",
                tone = TrendInsightTone.EMERALD
            )
        }

        return insights.take(2)
    }

    private fun computeDurationTrend(
        currentValues: List<Long>,
        previousValues: List<Long>
    ): TrendMetricSummary {
        if (currentValues.size < MIN_DAYS_FOR_AVERAGE) {
            return TrendMetricSummary(
                formattedValue = NOT_ENOUGH_DATA_LABEL,
                deltaText = null,
                sampleDays = currentValues.size,
                hasEnoughData = false
            )
        }

        val currentAvgMs = currentValues.sum() / currentValues.size.toLong()
        val deltaText = if (previousValues.size >= MIN_DAYS_FOR_AVERAGE) {
            val prevAvgMs = previousValues.sum() / previousValues.size.toLong()
            formatSignedDurationDeltaMs(currentAvgMs - prevAvgMs)
        } else {
            null
        }

        return TrendMetricSummary(
            formattedValue = formatDurationMs(currentAvgMs),
            deltaText = deltaText,
            sampleDays = currentValues.size,
            hasEnoughData = true
        )
    }

    private fun computePercentageTrend(
        currentRates: List<Double>,
        previousRates: List<Double>
    ): TrendMetricSummary {
        if (currentRates.size < MIN_DAYS_FOR_AVERAGE) {
            return TrendMetricSummary(
                formattedValue = NOT_ENOUGH_DATA_LABEL,
                deltaText = null,
                sampleDays = currentRates.size,
                hasEnoughData = false
            )
        }

        val currentAvgPct = currentRates.average().roundToInt()
        val deltaText = if (previousRates.size >= MIN_DAYS_FOR_AVERAGE) {
            val prevAvgPct = previousRates.average().roundToInt()
            val diff = currentAvgPct - prevAvgPct
            if (diff == 0) "0%" else String.format(Locale.US, "%+d%%", diff)
        } else {
            null
        }

        return TrendMetricSummary(
            formattedValue = "$currentAvgPct%",
            deltaText = deltaText,
            sampleDays = currentRates.size,
            hasEnoughData = true
        )
    }

    private fun computeScaleTrend(
        currentValues: List<Double>,
        previousValues: List<Double>
    ): TrendMetricSummary {
        if (currentValues.size < MIN_DAYS_FOR_AVERAGE) {
            return TrendMetricSummary(
                formattedValue = NOT_ENOUGH_DATA_LABEL,
                deltaText = null,
                sampleDays = currentValues.size,
                hasEnoughData = false
            )
        }

        val currentAvg = currentValues.average()
        val deltaText = if (previousValues.size >= MIN_DAYS_FOR_AVERAGE) {
            val prevAvg = previousValues.average()
            val diff = currentAvg - prevAvg
            if (abs(diff) < 0.05) {
                "0.0"
            } else {
                String.format(Locale.US, "%+.1f", diff)
            }
        } else {
            null
        }

        return TrendMetricSummary(
            formattedValue = String.format(Locale.US, "%.1f / 5", currentAvg),
            deltaText = deltaText,
            sampleDays = currentValues.size,
            hasEnoughData = true
        )
    }

    private fun effectiveScreenMs(metrics: DailyRollupMetrics): Long? {
        return when {
            metrics.totalAppForegroundMs > 0L -> metrics.totalAppForegroundMs
            metrics.totalScreenOnMs > 0L -> metrics.totalScreenOnMs
            else -> null
        }
    }

    private fun taskCompletionRatePct(metrics: DailyRollupMetrics): Double? {
        val total = metrics.tasksDone + metrics.tasksDoneLate + metrics.tasksMissed + metrics.tasksOpen
        if (total <= 0) return null
        val completed = metrics.tasksDone + metrics.tasksDoneLate
        return (completed.toDouble() / total.toDouble()) * 100.0
    }

    fun formatDurationMs(durationMs: Long): String {
        val totalMinutes = (durationMs / 60_000L).coerceAtLeast(0L)
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours > 0L) "${hours}h ${minutes}m" else "${minutes}m"
    }

    private fun formatSignedDurationDeltaMs(deltaMs: Long): String {
        val absMinutes = abs(deltaMs) / 60_000L
        if (absMinutes == 0L) return "0m"
        val sign = if (deltaMs >= 0L) "+" else "-"
        val hours = absMinutes / 60L
        val minutes = absMinutes % 60L
        return if (hours > 0L) "$sign${hours}h ${minutes}m" else "$sign${minutes}m"
    }
}
