package app.lifeos.spikea.ui

import app.lifeos.spikea.data.DaySelection
import app.lifeos.spikea.domain.AnnotatedUsageEvent
import app.lifeos.spikea.domain.AppForegroundTotal
import app.lifeos.spikea.domain.CloserMetric
import app.lifeos.spikea.domain.DayUsageReport
import app.lifeos.spikea.domain.DigitalWellbeingComparison
import app.lifeos.spikea.domain.MetricDelta
import app.lifeos.spikea.domain.UsageEventType
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpikeAScreen(
    uiState: SpikeAUiState,
    snackbarHostState: SnackbarHostState,
    onGrantUsageAccess: () -> Unit,
    onSelectDay: (DaySelection) -> Unit,
    onRefresh: () -> Unit,
    onSelectTab: (SpikeATab) -> Unit,
    onDigitalWellbeingInputChange: (String) -> Unit,
    onSelectEventTypeFilter: (UsageEventType?) -> Unit,
    onPackageFilterChange: (String) -> Unit,
    onCopyLog: () -> Unit,
    onSaveTxt: () -> Unit,
    modifier: Modifier = Modifier
) {
    val zoneId = remember { ZoneId.systemDefault() }
    val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.US) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Life OS — Spike A") }
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!uiState.hasUsageAccess) {
                item(key = "permission_banner") {
                    PermissionRequiredBanner(onGrantUsageAccess = onGrantUsageAccess)
                }
            }

            item(key = "top_controls") {
                TopControlsCard(
                    selectedDay = uiState.selectedDay,
                    selectedTab = uiState.selectedTab,
                    hasReport = uiState.report != null,
                    isLoading = uiState.isLoading,
                    onSelectDay = onSelectDay,
                    onRefresh = onRefresh,
                    onSelectTab = onSelectTab,
                    onCopyLog = onCopyLog,
                    onSaveTxt = onSaveTxt
                )
            }

            if (uiState.isLoading) {
                item(key = "loading") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            uiState.errorMessage?.let { error ->
                item(key = "error") {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = error,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            val report = uiState.report
            if (uiState.hasUsageAccess && report != null) {
                when (uiState.selectedTab) {
                    SpikeATab.SUMMARY -> {
                        item(key = "summary_totals") {
                            SummaryTotalsCard(report = report)
                        }

                        item(key = "dw_comparison") {
                            DigitalWellbeingComparisonCard(
                                input = uiState.digitalWellbeingInput,
                                comparison = uiState.comparison,
                                onInputChange = onDigitalWellbeingInputChange
                            )
                        }

                        item(key = "event_counts") {
                            EventCountsCard(eventCounts = report.eventCounts)
                        }

                        item(key = "per_app_header") {
                            Text(
                                text = "Per-App Foreground Time (${report.perAppForeground.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }

                        if (report.perAppForeground.isEmpty()) {
                            item(key = "per_app_empty") {
                                Text(
                                    text = "No foreground app sessions recorded for this window.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(
                                items = report.perAppForeground,
                                key = { it.packageName }
                            ) { app ->
                                PerAppRowCard(app = app)
                            }
                        }
                    }

                    SpikeATab.RAW_TIMELINE -> {
                        item(key = "timeline_filters") {
                            TimelineFiltersSection(
                                selectedType = uiState.selectedEventTypeFilter,
                                packageQuery = uiState.packageFilterQuery,
                                totalCount = report.timeline.size,
                                filteredCount = uiState.filteredTimeline.size,
                                onSelectType = onSelectEventTypeFilter,
                                onPackageQueryChange = onPackageFilterChange
                            )
                        }

                        if (uiState.filteredTimeline.isEmpty()) {
                            item(key = "timeline_empty") {
                                Text(
                                    text = "No events match the current filters.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(
                                items = uiState.filteredTimeline,
                                key = { it.id }
                            ) { item ->
                                RawEventRowCard(
                                    item = item,
                                    zoneId = zoneId,
                                    timeFormatter = timeFormatter
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRequiredBanner(
    onGrantUsageAccess: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Usage Access Permission Required",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Text(
                text = "Grant Usage data access to Life OS Spike A in Settings so UsageStatsManager can read screen, keyguard, and app events.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Button(onClick = onGrantUsageAccess) {
                Text("Grant Usage Access")
            }
        }
    }
}

@Composable
private fun TopControlsCard(
    selectedDay: DaySelection,
    selectedTab: SpikeATab,
    hasReport: Boolean,
    isLoading: Boolean,
    onSelectDay: (DaySelection) -> Unit,
    onRefresh: () -> Unit,
    onSelectTab: (SpikeATab) -> Unit,
    onCopyLog: () -> Unit,
    onSaveTxt: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DaySelection.entries.forEach { day ->
                    FilterChip(
                        selected = selectedDay == day,
                        onClick = { onSelectDay(day) },
                        label = { Text(day.label) }
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = onRefresh,
                    enabled = !isLoading
                ) {
                    Text("Refresh")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpikeATab.entries.forEach { tab ->
                    FilterChip(
                        selected = selectedTab == tab,
                        onClick = { onSelectTab(tab) },
                        label = { Text(tab.label) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onCopyLog,
                    enabled = hasReport && !isLoading,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Copy Log")
                }
                OutlinedButton(
                    onClick = onSaveTxt,
                    enabled = hasReport && !isLoading,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save .txt")
                }
            }
        }
    }
}

@Composable
private fun SummaryTotalsCard(report: DayUsageReport) {
    Card(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Summary Totals (00:00 Local)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            MetricRow(
                label = "Total Screen-On Time",
                value = formatDuration(report.totalScreenOnMs)
            )
            MetricRow(
                label = "Total App-Foreground Time",
                value = formatDuration(report.totalAppForegroundMs)
            )
            MetricRow(
                label = "Unlock Count (KEYGUARD_HIDDEN)",
                value = report.unlockCount.toString()
            )
        }
    }
}

@Composable
private fun DigitalWellbeingComparisonCard(
    input: String,
    comparison: DigitalWellbeingComparison?,
    onInputChange: (String) -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Digital Wellbeing Comparison",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                label = { Text("Digital Wellbeing Total") },
                placeholder = { Text("e.g. 145 or 2h 25m or 2:25") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (input.isNotBlank() && comparison == null) {
                Text(
                    text = "Enter minutes (e.g. 145), H:MM (e.g. 2:25), or Xh Ym (e.g. 2h 25m).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (comparison != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DeltaComparisonTile(
                        title = "Screen-On vs DW",
                        delta = comparison.screenOnDelta,
                        isCloser = comparison.closerMetric == CloserMetric.SCREEN_ON ||
                            comparison.closerMetric == CloserMetric.EQUAL,
                        modifier = Modifier.weight(1f)
                    )
                    DeltaComparisonTile(
                        title = "App-FG vs DW",
                        delta = comparison.appForegroundDelta,
                        isCloser = comparison.closerMetric == CloserMetric.APP_FOREGROUND ||
                            comparison.closerMetric == CloserMetric.EQUAL,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DeltaComparisonTile(
    title: String,
    delta: MetricDelta,
    isCloser: Boolean,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isCloser) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (isCloser) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = if (isCloser) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        null
    }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = border
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (isCloser) "$title (Closer)" else title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor
            )
            Text(
                text = String.format(Locale.US, "%+.1f min", delta.diffMinutes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = contentColor
            )
            val percentText = delta.diffPercent?.let {
                String.format(Locale.US, "%+.1f%%", it)
            } ?: "N/A"
            Text(
                text = "Diff: $percentText",
                style = MaterialTheme.typography.bodySmall,
                color = contentColor
            )
            Text(
                text = String.format(Locale.US, "Measured: %.1f min", delta.measuredMinutes),
                style = MaterialTheme.typography.bodySmall,
                color = contentColor
            )
        }
    }
}

@Composable
private fun EventCountsCard(eventCounts: Map<UsageEventType, Int>) {
    Card(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Event Type Counts (9 Types)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            UsageEventType.entries.forEach { type ->
                MetricRow(
                    label = type.displayName,
                    value = (eventCounts[type] ?: 0).toString()
                )
            }
        }
    }
}

@Composable
private fun PerAppRowCard(app: AppForegroundTotal) {
    Card(
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.appLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = formatDuration(app.durationMs),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
    }
}

@Composable
private fun TimelineFiltersSection(
    selectedType: UsageEventType?,
    packageQuery: String,
    totalCount: Int,
    filteredCount: Int,
    onSelectType: (UsageEventType?) -> Unit,
    onPackageQueryChange: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = packageQuery,
            onValueChange = onPackageQueryChange,
            label = { Text("Filter by package or class") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "filter_all") {
                FilterChip(
                    selected = selectedType == null,
                    onClick = { onSelectType(null) },
                    label = { Text("ALL") }
                )
            }
            items(
                items = UsageEventType.entries,
                key = { it.name }
            ) { type ->
                FilterChip(
                    selected = selectedType == type,
                    onClick = {
                        onSelectType(if (selectedType == type) null else type)
                    },
                    label = { Text(type.displayName) }
                )
            }
        }

        Text(
            text = "Showing $filteredCount of $totalCount events",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun RawEventRowCard(
    item: AnnotatedUsageEvent,
    zoneId: ZoneId,
    timeFormatter: DateTimeFormatter
) {
    val timeText = remember(item.event.timestampMs, zoneId) {
        Instant.ofEpochMilli(item.event.timestampMs).atZone(zoneId).format(timeFormatter)
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.event.type.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = item.event.packageName,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (!item.event.className.isNullOrBlank()) {
                Text(
                    text = item.event.className,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (item.isForceClosed || item.isIgnoredBetweenShutdownAndStartup) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (item.isForceClosed) {
                        val closedLabel = if (item.forceClosedPackages.isNotEmpty()) {
                            "FORCE_CLOSED: ${item.forceClosedPackages.joinToString(",")}"
                        } else {
                            "FORCE_CLOSED"
                        }
                        StatusBadge(
                            text = closedLabel,
                            isError = false
                        )
                    }
                    if (item.isIgnoredBetweenShutdownAndStartup) {
                        StatusBadge(
                            text = "IGNORED_BETWEEN_SHUTDOWN_AND_STARTUP",
                            isError = true
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(
    text: String,
    isError: Boolean
) {
    val bg = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val fg = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun MetricRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs.coerceAtLeast(0L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%dh %02dm %02ds", hours, minutes, seconds)
}
