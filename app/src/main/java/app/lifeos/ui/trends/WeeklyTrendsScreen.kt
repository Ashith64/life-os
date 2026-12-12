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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lifeos.ui.components.ObsidianSplineChart
import app.lifeos.ui.screen.formatDuration
import app.lifeos.ui.theme.LifeOsColors
import app.lifeos.ui.theme.pressScaleClickable
import app.lifeos.ui.today.TrendMetricSummary
import kotlin.math.roundToInt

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
            // 1. Header + 7D / 14D Segmented Pill
            item(key = "trends_header", contentType = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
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
                        Column {
                            Text(
                                text = "Analytics & Trends",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = LifeOsColors.TextPrimary
                            )
                            if (uiState.dateRangeLabel.isNotEmpty()) {
                                Text(
                                    text = uiState.dateRangeLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = LifeOsColors.TextSecondary
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .background(LifeOsColors.SurfaceCard, RoundedCornerShape(50))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        listOf(7, 14).forEach { days ->
                            val selected = uiState.windowDays == days
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (selected) LifeOsColors.Indigo else Color.Transparent,
                                modifier = Modifier.pressScaleClickable { onSelectWindowDays(days) }
                            ) {
                                Text(
                                    text = "${days}D",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) Color.White else LifeOsColors.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. Glowing Sleep Duration Spline Card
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
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "SLEEP DURATION",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LifeOsColors.TextSecondary
                                )
                                Text(
                                    text = "${uiState.selectedDate}: ${formatDuration(selectedSleepMs)}",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    fontWeight = FontWeight.SemiBold,
                                    color = LifeOsColors.TextPrimary
                                )
                            }
                            report.sleepDuration.deltaText?.let { delta ->
                                DeltaBadge(text = delta, accent = LifeOsColors.Violet)
                            }
                        }

                        ObsidianSplineChart(
                            days = uiState.sleepBars,
                            selectedDate = uiState.selectedDate,
                            lineStartColor = LifeOsColors.Indigo,
                            lineEndColor = LifeOsColors.Violet,
                            targetDurationMs = 8L * 60L * 60L * 1_000L,
                            targetLabel = "8h goal",
                            onSelectDate = onSelectDate,
                            chartHeight = 160.dp
                        )
                    }
                }
            }

            // 3. Glowing Screen Time Spline Card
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
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "SCREEN TIME",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LifeOsColors.TextSecondary
                                )
                                Text(
                                    text = "${uiState.selectedDate}: ${formatDuration(selectedScreenMs)}",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    fontWeight = FontWeight.SemiBold,
                                    color = LifeOsColors.TextPrimary
                                )
                            }
                            report.screenTime.deltaText?.let { delta ->
                                DeltaBadge(text = delta, accent = LifeOsColors.Amber)
                            }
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

            // 4. 2x2 Summary Bento Grid
            item(key = "summary_top", contentType = "grid") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ObsidianTrendMetricCard(
                        title = "AVG SLEEP",
                        summary = report.sleepDuration,
                        accent = LifeOsColors.Indigo,
                        modifier = Modifier.weight(1f)
                    )
                    ObsidianTrendMetricCard(
                        title = "AVG SCREEN",
                        summary = report.screenTime,
                        accent = LifeOsColors.Amber,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "summary_bottom", contentType = "grid") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ObsidianTrendMetricCard(
                        title = "TASKS DONE",
                        summary = report.taskCompletion,
                        accent = LifeOsColors.Emerald,
                        extraLabel = selectedPoint?.let { "${it.tasksCompletionPct.roundToInt()}% on day" },
                        modifier = Modifier.weight(1f)
                    )
                    ObsidianTrendMetricCard(
                        title = "AVG MOOD",
                        summary = report.mood,
                        accent = LifeOsColors.JournalPurple,
                        extraLabel = selectedPoint?.avgMood?.let { "Day: ${String.format("%.1f", it)}" },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 5. Energy & Stress Summary Row
            item(key = "energy_stress_row", contentType = "grid") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ObsidianTrendMetricCard(
                        title = "AVG ENERGY",
                        summary = report.energy,
                        accent = LifeOsColors.Emerald,
                        modifier = Modifier.weight(1f)
                    )
                    ObsidianTrendMetricCard(
                        title = "AVG STRESS",
                        summary = report.stress,
                        accent = LifeOsColors.Coral,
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
                color = if (summary.hasEnoughData) LifeOsColors.TextPrimary else LifeOsColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subtitle = extraLabel ?: summary.deltaText ?: "${summary.sampleDays}d logged"
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum"
                ),
                color = if (summary.deltaText != null) accent else LifeOsColors.TextSecondary,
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
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
