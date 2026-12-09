package app.lifeos.ui.settings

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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.LifeOsGroupedShapes
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class DebugKeyValue(
    val id: String,
    val label: String,
    val value: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageDebugScreen(
    uiState: UsageDebugUiState,
    onRunCatchUpNow: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = uiState.collectorState
    val open = cs.openSessionState

    val stateRows = listOf(
        DebugKeyValue("wm", "Watermark", formatFullTs(cs.watermarkTsUtc)),
        DebugKeyValue("last_run", "Last Run", formatFullTs(cs.lastCollectorRunTs)),
        DebugKeyValue("last_src", "Last Source", cs.lastCollectorSource ?: "—"),
        DebugKeyValue("last_err", "Last Error", cs.lastCollectorError ?: "None"),
        DebugKeyValue("open_pkg", "Open App", open.openAppPackage ?: "None"),
        DebugKeyValue("open_start", "Open Start", formatFullTs(open.openAppStartTs ?: 0L)),
        DebugKeyValue("interactive", "Screen Interactive", open.isScreenInteractive.toString()),
        DebugKeyValue("powered_off", "Powered Off Flag", open.isPoweredOff.toString())
    )

    val streamRows = listOf(
        DebugKeyValue("st_screen", "screen", uiState.screenEventCountToday.toString()),
        DebugKeyValue("st_app", "app_session", uiState.appSessionCountToday.toString()),
        DebugKeyValue("st_batt", "battery", uiState.batteryCountToday.toString()),
        DebugKeyValue("st_hb", "heartbeat", uiState.heartbeatCountToday.toString())
    )

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = "Usage Collector Debug",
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
                start = LifeOsDimens.ScreenHorizontalPadding,
                end = LifeOsDimens.ScreenHorizontalPadding,
                top = 8.dp,
                bottom = 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
        ) {
            item(key = "manual_action") {
                Surface(
                    shape = LifeOsGroupedShapes.SingleItem,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onRunCatchUpNow,
                            enabled = !uiState.isRunningCatchUp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (uiState.isRunningCatchUp) {
                                    "Collecting & Rebuilding..."
                                } else {
                                    "Run Catch-Up & Rebuild Rollup"
                                }
                            )
                        }
                        if (!uiState.lastManualStatus.isNullOrBlank()) {
                            Text(
                                text = uiState.lastManualStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            item(key = "hdr_state") {
                SectionHeader("COLLECTOR STATE & OPEN SESSION")
            }
            itemsIndexed(stateRows, key = { _, r -> r.id }) { index, row ->
                DebugRowCard(row = row, shape = groupedShapeFor(index, stateRows.size))
            }

            item(key = "hdr_streams") {
                SectionHeader("TODAY STREAM COUNTS (${uiState.todayDate})")
            }
            itemsIndexed(streamRows, key = { _, r -> r.id }) { index, row ->
                DebugRowCard(
                    row = row,
                    shape = groupedShapeFor(index, streamRows.size),
                    monospaceLabel = true
                )
            }

            if (uiState.recentHeartbeats.isNotEmpty()) {
                item(key = "hdr_heartbeats") {
                    SectionHeader("RECENT HEARTBEATS")
                }
                itemsIndexed(uiState.recentHeartbeats, key = { _, item -> "hb_${item.id}" }) { index, item ->
                    DebugRowCard(
                        row = DebugKeyValue(item.id, item.timestampLabel, item.detail),
                        shape = groupedShapeFor(index, uiState.recentHeartbeats.size),
                        monospaceLabel = true
                    )
                }
            }

            if (uiState.recentBatterySnapshots.isNotEmpty()) {
                item(key = "hdr_battery") {
                    SectionHeader("RECENT BATTERY SNAPSHOTS")
                }
                itemsIndexed(uiState.recentBatterySnapshots, key = { _, item -> "bat_${item.id}" }) { index, item ->
                    DebugRowCard(
                        row = DebugKeyValue(item.id, item.timestampLabel, item.detail),
                        shape = groupedShapeFor(index, uiState.recentBatterySnapshots.size),
                        monospaceLabel = true
                    )
                }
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
private fun DebugRowCard(
    row: DebugKeyValue,
    shape: Shape,
    monospaceLabel: Boolean = false
) {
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
            Text(
                text = row.label,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = if (monospaceLabel) FontFamily.Monospace else FontFamily.Default,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(end = 12.dp)
            )
            Text(
                text = row.value,
                style = MaterialTheme.typography.bodySmall,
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

private fun formatFullTs(tsUtc: Long): String {
    if (tsUtc <= 0L) return "—"
    return Instant.ofEpochMilli(tsUtc)
        .atZone(ZoneId.systemDefault())
        .format(FULL_TS_FORMATTER)
}

private val FULL_TS_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)
