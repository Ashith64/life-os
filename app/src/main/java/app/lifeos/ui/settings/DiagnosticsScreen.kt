package app.lifeos.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.LifeOsGroupedShapes

private data class DiagnosticRow(
    val id: String,
    val label: String,
    val value: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    uiState: DiagnosticsUiState,
    onOpenUsageDebug: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var schemaTapCount by remember { mutableIntStateOf(0) }

    val systemRows = listOf(
        DiagnosticRow("app_version", "App Version", uiState.appVersion),
        DiagnosticRow("schema_version", "Room Schema Version", "v${uiState.schemaVersion}"),
        DiagnosticRow("day_cutoff", "Day Cutoff Hour", uiState.formattedCutoffHour)
    )

    val counts = uiState.tableCounts
    val tableRows = listOf(
        DiagnosticRow("tbl_events", "events", counts.eventsCount.toString()),
        DiagnosticRow("tbl_task_templates", "task_templates", counts.taskTemplatesCount.toString()),
        DiagnosticRow("tbl_task_instances", "task_instances", counts.taskInstancesCount.toString()),
        DiagnosticRow("tbl_journal_questions", "journal_questions", counts.journalQuestionsCount.toString()),
        DiagnosticRow("tbl_journal_entries", "journal_entries", counts.journalEntriesCount.toString()),
        DiagnosticRow("tbl_attachments", "attachments", counts.attachmentsCount.toString()),
        DiagnosticRow("tbl_sleep_nights", "sleep_nights", counts.sleepNightsCount.toString()),
        DiagnosticRow("tbl_daily_rollups", "daily_rollups", counts.dailyRollupsCount.toString()),
        DiagnosticRow("tbl_sync_state", "sync_state", counts.syncStateCount.toString()),
        DiagnosticRow("tbl_pending_deletes", "pending_drive_deletes", counts.pendingDriveDeletesCount.toString())
    )

    val workerRows = listOf(
        DiagnosticRow("worker_heartbeat", "Last Heartbeat", uiState.lastHeartbeatStatus),
        DiagnosticRow("worker_rollup", "Last Rollup", uiState.lastRollupStatus),
        DiagnosticRow("worker_sync", "Last Drive Sync", uiState.lastDriveSyncStatus)
    )

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = "Diagnostics",
                    style = MaterialTheme.typography.headlineSmall
                )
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
                horizontal = LifeOsDimens.ScreenHorizontalPadding,
                vertical = 8.dp
            ),
            verticalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
        ) {
            item(key = "hdr_system") {
                SectionHeader("BUILD & SCHEMA")
            }
            itemsIndexed(systemRows, key = { _, r -> r.id }) { index, row ->
                val onRowClick = if (row.id == "schema_version") {
                    {
                        schemaTapCount += 1
                        if (schemaTapCount >= 5) {
                            schemaTapCount = 0
                            onOpenUsageDebug()
                        }
                    }
                } else {
                    null
                }
                DiagnosticRowCard(
                    row = row,
                    shape = groupedShapeFor(index, systemRows.size),
                    onClick = onRowClick
                )
            }

            item(key = "hdr_tables") {
                SectionHeader("LOCAL DATABASE ROW COUNTS")
            }
            itemsIndexed(tableRows, key = { _, r -> r.id }) { index, row ->
                DiagnosticRowCard(
                    row = row,
                    shape = groupedShapeFor(index, tableRows.size),
                    monospaceLabel = true
                )
            }

            item(key = "hdr_workers") {
                SectionHeader("BACKGROUND WORKERS & SYNC")
            }
            itemsIndexed(workerRows, key = { _, r -> r.id }) { index, row ->
                DiagnosticRowCard(row = row, shape = groupedShapeFor(index, workerRows.size))
            }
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

@Composable
private fun DiagnosticRowCard(
    row: DiagnosticRow,
    shape: Shape,
    monospaceLabel: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val cardModifier = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    } else {
        Modifier.fillMaxWidth()
    }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = cardModifier
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = LifeOsDimens.ListTileHorizontalPadding,
                vertical = LifeOsDimens.ListTileVerticalPadding
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = row.label,
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = if (monospaceLabel) FontFamily.Monospace else FontFamily.Default,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = row.value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun groupedShapeFor(index: Int, total: Int): Shape = when {
    total <= 1 -> LifeOsGroupedShapes.SingleItem
    index == 0 -> LifeOsGroupedShapes.VerticalTop
    index == total - 1 -> LifeOsGroupedShapes.VerticalBottom
    else -> LifeOsGroupedShapes.VerticalMiddle
}
