package app.lifeos.core.rollups

import app.lifeos.ui.today.TrendMetricSummary
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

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
    val dailyPoints: List<DailyTrendPoint>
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
            dailyPoints = dailyPoints
        )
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
