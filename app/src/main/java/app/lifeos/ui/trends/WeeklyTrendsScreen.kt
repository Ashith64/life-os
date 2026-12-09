package app.lifeos.ui.trends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lifeos.core.rollups.WeeklyTrendsCalculator
import app.lifeos.ui.screen.WeeklyBarChart
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.LifeOsGroupedShapes
import app.lifeos.ui.today.TrendMetricSummary
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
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
    val selectedSleepLabel = selectedPoint?.let {
        if (it.sleepHours > 0f) {
            WeeklyTrendsCalculator.formatDurationMs((it.sleepHours * 3_600_000f).toLong())
        } else {
            "No sleep logged"
        }
    } ?: "No data"
    val selectedScreenLabel = selectedPoint?.let {
        if (it.screenMinutes > 0) {
            WeeklyTrendsCalculator.formatDurationMs(it.screenMinutes * 60_000L)
        } else {
            "0m"
        }
    } ?: "No data"

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = "Weekly Trends",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    if (uiState.dateRangeLabel.isNotEmpty()) {
                        Text(
                            text = uiState.dateRangeLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = LifeOsDimens.ScreenHorizontalPadding,
                end = LifeOsDimens.ScreenHorizontalPadding,
                top = 4.dp,
                bottom = 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
        ) {
            // 1. 7d / 14d window toggle
            item(key = "window_toggle") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = uiState.windowDays == 7,
                        onClick = { onSelectWindowDays(7) },
                        label = { Text("Last 7 days") }
                    )
                    FilterChip(
                        selected = uiState.windowDays == 14,
                        onClick = { onSelectWindowDays(14) },
                        label = { Text("Last 14 days") }
                    )
                }
            }

            // 2. 2x2 Mindful summary grid
            item(key = "summary_grid_top") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
                ) {
                    TrendGlanceCard(
                        title = "Avg Sleep",
                        summary = report.sleepDuration,
                        shape = LifeOsGroupedShapes.GridTopLeft,
                        highlighted = true,
                        modifier = Modifier.weight(1f)
                    )
                    TrendGlanceCard(
                        title = "Avg Screen",
                        summary = report.screenTime,
                        shape = LifeOsGroupedShapes.GridTopRight,
                        highlighted = false,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "summary_grid_bottom") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
                ) {
                    TrendGlanceCard(
                        title = "Tasks Done",
                        summary = report.taskCompletion,
                        shape = LifeOsGroupedShapes.GridBottomLeft,
                        highlighted = false,
                        modifier = Modifier.weight(1f)
                    )
                    TrendGlanceCard(
                        title = "Avg Mood",
                        summary = report.mood,
                        shape = LifeOsGroupedShapes.GridBottomRight,
                        highlighted = false,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 3. Sleep duration trend chart
            item(key = "hdr_sleep_chart") {
                SectionHeader("SLEEP DURATION (${uiState.windowDays}D)")
            }

            item(key = "sleep_chart_card") {
                Surface(
                    shape = LifeOsGroupedShapes.SingleItem,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${uiState.selectedDate}: $selectedSleepLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                        )
                        WeeklyBarChart(
                            days = uiState.sleepBars,
                            selectedDate = uiState.selectedDate,
                            onSelectDate = onSelectDate
                        )
                    }
                }
            }

            // 4. Screen time trend chart
            item(key = "hdr_screen_chart") {
                SectionHeader("SCREEN TIME (${uiState.windowDays}D)")
            }

            item(key = "screen_chart_card") {
                Surface(
                    shape = LifeOsGroupedShapes.SingleItem,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${uiState.selectedDate}: $selectedScreenLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                        )
                        WeeklyBarChart(
                            days = uiState.screenBars,
                            selectedDate = uiState.selectedDate,
                            onSelectDate = onSelectDate
                        )
                    }
                }
            }

            // 5. Tasks & Wellbeing detail cards
            item(key = "hdr_wellbeing") {
                SectionHeader("TASKS & WELLBEING")
            }

            item(key = "row_tasks") {
                val dayTaskSuffix = selectedPoint?.let {
                    " • ${uiState.selectedDate}: ${it.tasksCompletionPct.roundToInt()}%"
                }.orEmpty()
                TrendDetailRow(
                    title = "Task Completion",
                    summary = report.taskCompletion,
                    extraDetail = dayTaskSuffix,
                    shape = LifeOsGroupedShapes.VerticalTop
                )
            }

            item(key = "row_mood") {
                val dayMoodSuffix = selectedPoint?.avgMood?.let {
                    String.format(Locale.US, " • %s: %.1f", uiState.selectedDate, it)
                }.orEmpty()
                TrendDetailRow(
                    title = "Mood",
                    summary = report.mood,
                    extraDetail = dayMoodSuffix,
                    shape = LifeOsGroupedShapes.VerticalMiddle
                )
            }

            item(key = "row_energy") {
                TrendDetailRow(
                    title = "Energy",
                    summary = report.energy,
                    extraDetail = "",
                    shape = LifeOsGroupedShapes.VerticalMiddle
                )
            }

            item(key = "row_stress") {
                TrendDetailRow(
                    title = "Stress",
                    summary = report.stress,
                    extraDetail = "",
                    shape = LifeOsGroupedShapes.VerticalBottom
                )
            }
        }
    }
}

@Composable
private fun TrendGlanceCard(
    title: String,
    summary: TrendMetricSummary,
    shape: Shape,
    highlighted: Boolean,
    modifier: Modifier = Modifier
) {
    val containerColor = if (highlighted) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val primaryTextColor = if (highlighted) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondaryTextColor = if (highlighted) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val subtitleText = buildString {
        append(title)
        if (summary.hasEnoughData && !summary.deltaText.isNullOrBlank()) {
            append(" • ")
            append(summary.deltaText)
        } else if (!summary.hasEnoughData) {
            append(" (${summary.sampleDays}/${WeeklyTrendsCalculator.MIN_DAYS_FOR_AVERAGE}d)")
        }
    }

    Surface(
        shape = shape,
        color = containerColor,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = summary.formattedValue,
                style = if (summary.hasEnoughData) {
                    MaterialTheme.typography.headlineSmall
                } else {
                    MaterialTheme.typography.bodyMedium
                },
                color = if (summary.hasEnoughData) primaryTextColor else secondaryTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodySmall,
                color = secondaryTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TrendDetailRow(
    title: String,
    summary: TrendMetricSummary,
    extraDetail: String,
    shape: Shape
) {
    val subtitle = if (summary.hasEnoughData) {
        val delta = summary.deltaText?.let { " • vs prev: $it" }.orEmpty()
        "${summary.sampleDays} day(s) sampled$delta$extraDetail"
    } else {
        "Needs ${WeeklyTrendsCalculator.MIN_DAYS_FOR_AVERAGE}+ days (${summary.sampleDays} recorded)"
    }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = LifeOsDimens.ListTileHorizontalPadding,
                vertical = LifeOsDimens.ListTileVerticalPadding
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = summary.formattedValue,
                style = if (summary.hasEnoughData) {
                    MaterialTheme.typography.titleMedium
                } else {
                    MaterialTheme.typography.bodySmall
                },
                color = if (summary.hasEnoughData) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp, start = 4.dp)
    )
}
