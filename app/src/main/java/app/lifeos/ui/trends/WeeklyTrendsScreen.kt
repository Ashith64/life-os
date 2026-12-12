package app.lifeos.ui.trends

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lifeos.core.rollups.TrendInsight
import app.lifeos.core.rollups.TrendInsightTone
import app.lifeos.ui.components.CapsuleProgressBar
import app.lifeos.ui.components.LifeOsFormatters
import app.lifeos.ui.components.ObsidianSplineChart
import app.lifeos.ui.screen.formatDuration
import app.lifeos.ui.theme.LifeOsColors
import app.lifeos.ui.theme.pressScaleClickable
import app.lifeos.ui.today.TrendMetricSummary
import kotlin.math.roundToInt

private data class TimeWindowOption(
    val days: Int,
    val label: String
)

private val TREND_WINDOWS = listOf(
    TimeWindowOption(7, "7D"),
    TimeWindowOption(14, "14D"),
    TimeWindowOption(30, "Monthly"),
    TimeWindowOption(365, "Yearly")
)

@Composable
fun WeeklyTrendsScreen(
    uiState: WeeklyTrendsUiState,
    onSelectWindowDays: (Int) -> Unit,
    onSelectDate: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val report = uiState.report
    val selectedPoint = uiState.selectedDayPoint
    val selectedSleepMs = uiState.sleepBars.firstOrNull { it.localDate == uiState.selectedDate }?.durationMs ?: 0L
    val selectedScreenMs = uiState.screenBars.firstOrNull { it.localDate == uiState.selectedDate }?.durationMs ?: 0L
    val formattedRange = remember(uiState.dateRangeLabel) {
        val parts = uiState.dateRangeLabel.split(" – ")
        if (parts.size == 2) LifeOsFormatters.formatDisplayDateRange(parts[0], parts[1]) else uiState.dateRangeLabel
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(LifeOsColors.Canvas)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header
            item(key = "trends_header", contentType = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = LifeOsColors.TextPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Analytics & Trends",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = LifeOsColors.TextPrimary
                        )
                        if (formattedRange.isNotEmpty()) {
                            Text(
                                text = formattedRange,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = LifeOsColors.TextSecondary
                            )
                        }
                    }
                }
            }

            // 2. Segmented Timeframe Pill: [7D | 14D | Monthly | Yearly]
            item(key = "timeframe_selector", contentType = "tabs") {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TREND_WINDOWS.forEach { option ->
                            val selected = uiState.windowDays == option.days
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (selected) LifeOsColors.Cyan.copy(alpha = 0.16f) else Color.Transparent,
                                border = if (selected) {
                                    BorderStroke(1.dp, LifeOsColors.Cyan.copy(alpha = 0.55f))
                                } else {
                                    null
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .pressScaleClickable { onSelectWindowDays(option.days) }
                            ) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) LifeOsColors.Cyan else LifeOsColors.TextSecondary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 3. Minimalist Pattern Insights Strip
            if (report.insights.isNotEmpty()) {
                item(key = "insights_strip", contentType = "insights") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        report.insights.forEach { insight ->
                            InsightMiniCard(
                                insight = insight,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 4. Task Completion & Execution Analytics Card
            item(key = "task_analytics_card", contentType = "task_analytics") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.Emerald.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Task Completion Analytics",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = LifeOsColors.TextPrimary
                            )
                            DeltaBadge(
                                text = "${report.taskStreakDays}d streak",
                                accent = LifeOsColors.Emerald
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Text(
                                text = if (report.taskCompletion.hasEnoughData) {
                                    report.taskCompletion.formattedValue
                                } else {
                                    "${report.tasksCompletedTotal} done"
                                },
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                fontWeight = FontWeight.Bold,
                                color = LifeOsColors.Emerald
                            )
                            Text(
                                text = "${report.tasksCompletedTotal} completed • ${report.tasksOnTimePct}% on-time",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = LifeOsColors.TextSecondary
                            )
                        }

                        val barPct = if (report.tasksCompletedTotal > 0) {
                            (report.tasksOnTimePct / 100f).coerceIn(0f, 1f)
                        } else 0f
                        CapsuleProgressBar(
                            progress = barPct,
                            startColor = LifeOsColors.Emerald,
                            endColor = LifeOsColors.EmeraldLight,
                            height = 7.dp
                        )
                    }
                }
            }

            // 5. Glowing Sleep Duration Spline Card
            item(key = "sleep_spline", contentType = "chart") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Sleep Duration & Quality",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LifeOsColors.TextSecondary
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (selectedSleepMs > 0L) {
                                            formatDuration(selectedSleepMs)
                                        } else {
                                            report.sleepDuration.formattedValue
                                        },
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        color = LifeOsColors.TextPrimary
                                    )
                                    report.sleepDuration.deltaText?.let { delta ->
                                        DeltaBadge(text = delta, accent = LifeOsColors.Cyan)
                                    }
                                }
                            }
                            Text(
                                text = "8h goal",
                                style = MaterialTheme.typography.labelSmall,
                                color = LifeOsColors.TextSecondary
                            )
                        }

                        ObsidianSplineChart(
                            days = uiState.sleepBars,
                            selectedDate = uiState.selectedDate,
                            lineStartColor = LifeOsColors.Indigo,
                            lineEndColor = LifeOsColors.Cyan,
                            targetDurationMs = 8L * 60L * 60L * 1_000L,
                            onSelectDate = onSelectDate,
                            chartHeight = 158.dp
                        )
                    }
                }
            }

            // 6. Glowing Screen Time Spline Card
            item(key = "screen_spline", contentType = "chart") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Screen Time",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LifeOsColors.TextSecondary
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (selectedScreenMs > 0L) {
                                            formatDuration(selectedScreenMs)
                                        } else {
                                            report.screenTime.formattedValue
                                        },
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontFeatureSettings = "tnum"
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        color = LifeOsColors.TextPrimary
                                    )
                                    report.screenTime.deltaText?.let { delta ->
                                        DeltaBadge(text = delta, accent = LifeOsColors.Amber)
                                    }
                                }
                            }
                            Text(
                                text = LifeOsFormatters.formatDisplayDate(uiState.selectedDate),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = LifeOsColors.TextSecondary
                            )
                        }

                        ObsidianSplineChart(
                            days = uiState.screenBars,
                            selectedDate = uiState.selectedDate,
                            lineStartColor = LifeOsColors.Amber,
                            lineEndColor = LifeOsColors.AmberLight,
                            onSelectDate = onSelectDate,
                            chartHeight = 152.dp
                        )
                    }
                }
            }

            // 7. 2x3 Minimalist Tabular Metric Grid
            item(key = "grid_row_1", contentType = "grid") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ObsidianTrendMetricCard(
                        title = "Avg Sleep",
                        summary = report.sleepDuration,
                        accent = LifeOsColors.Cyan,
                        modifier = Modifier.weight(1f)
                    )
                    ObsidianTrendMetricCard(
                        title = "Avg Screen",
                        summary = report.screenTime,
                        accent = LifeOsColors.Amber,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "grid_row_2", contentType = "grid") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ObsidianTrendMetricCard(
                        title = "Avg Steps",
                        summary = report.avgSteps,
                        accent = LifeOsColors.Emerald,
                        modifier = Modifier.weight(1f)
                    )
                    ObsidianTrendMetricCard(
                        title = "Tasks %",
                        summary = report.taskCompletion,
                        accent = LifeOsColors.EmeraldLight,
                        extraLabel = selectedPoint?.let { "Day: ${it.tasksCompletionPct.roundToInt()}%" },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "grid_row_3", contentType = "grid") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ObsidianTrendMetricCard(
                        title = "Mood",
                        summary = report.mood,
                        accent = LifeOsColors.Cyan,
                        extraLabel = selectedPoint?.avgMood?.let { "Day: ${String.format("%.1f", it)}" },
                        modifier = Modifier.weight(1f)
                    )
                    ObsidianTrendMetricCard(
                        title = "Energy",
                        summary = report.energy,
                        accent = LifeOsColors.Emerald,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "trends_bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun InsightMiniCard(
    insight: TrendInsight,
    modifier: Modifier = Modifier
) {
    val dotColor = when (insight.tone) {
        TrendInsightTone.CYAN -> LifeOsColors.Cyan
        TrendInsightTone.EMERALD -> LifeOsColors.Emerald
        TrendInsightTone.AMBER -> LifeOsColors.Amber
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LifeOsColors.SurfaceCard,
        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = insight.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFeatureSettings = "tnum"
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = LifeOsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = insight.detail,
                style = MaterialTheme.typography.labelSmall,
                color = LifeOsColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ObsidianTrendMetricCard(
    title: String,
    summary: TrendMetricSummary,
    accent: Color,
    modifier: Modifier = Modifier,
    extraLabel: String? = null
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = LifeOsColors.SurfaceCard,
        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = LifeOsColors.TextSecondary
            )
            Text(
                text = if (summary.hasEnoughData) summary.formattedValue else "Need 3d",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFeatureSettings = "tnum"
                ),
                fontWeight = FontWeight.Bold,
                color = if (summary.hasEnoughData) accent else LifeOsColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subtitle = extraLabel ?: summary.deltaText ?: "${summary.sampleDays}d logged"
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum"
                ),
                color = LifeOsColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DeltaBadge(
    text: String,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = accent.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = accent,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}
