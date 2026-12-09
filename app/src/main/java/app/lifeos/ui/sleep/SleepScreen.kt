package app.lifeos.ui.sleep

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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import app.lifeos.ui.screen.WeeklyBarChart
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.LifeOsGroupedShapes

private const val SLEEP_DISCLAIMER_TEXT =
    "Sleep stages (REM/Deep) are not measured. Times are passive estimates calibrated from your confirmed nights."

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepScreen(
    uiState: SleepUiState,
    onSelectDate: (String) -> Unit,
    onRefreshToday: () -> Unit,
    onConfirmNight: (Long) -> Unit,
    onOpenEditor: (SleepNightDisplayItem) -> Unit,
    onOpenEditorForDate: (String) -> Unit,
    onDismissEditor: () -> Unit,
    onSaveEdit: (nightDate: String, bedTs: Long, wakeTs: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeNight = uiState.primaryNight

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = "Sleep",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    if (uiState.selectedDate.isNotEmpty()) {
                        Text(
                            text = uiState.selectedDate,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            actions = {
                IconButton(
                    onClick = onRefreshToday,
                    enabled = !uiState.isRecomputing
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Recompute sleep estimate"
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
            // 1. Passive estimation disclaimer banner
            item(key = "sleep_disclaimer") {
                Surface(
                    shape = LifeOsGroupedShapes.SingleItem,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = SLEEP_DISCLAIMER_TEXT,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 2. 2-column Mindful glance grid
            item(key = "glance_row") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
                ) {
                    Surface(
                        shape = LifeOsGroupedShapes.GridTopLeft,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = activeNight?.durationLabel ?: "—",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1
                            )
                            Text(
                                text = activeNight?.let { "${it.bedLabel} – ${it.wakeLabel}" } ?: "No sleep logged",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        shape = LifeOsGroupedShapes.GridTopRight,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = activeNight?.confidenceLabel ?: "—",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            Text(
                                text = when {
                                    activeNight == null -> "Unrecorded"
                                    activeNight.verified -> "Verified (${activeNight.source})"
                                    else -> "Estimate • ${activeNight.awakenings} wake(s)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 3. Selected night detail & Confirm / Edit actions
            item(key = "hdr_selected_night") {
                SectionHeader("NIGHT DETAILS (${uiState.selectedDate.ifEmpty { "—" }})")
            }

            item(key = "selected_night_card") {
                Surface(
                    shape = LifeOsGroupedShapes.SingleItem,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (activeNight != null) {
                        Column(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "${activeNight.bedLabel}  →  ${activeNight.wakeLabel}",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${activeNight.durationLabel} • ${activeNight.awakenings} awakenings",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Surface(
                                    shape = LifeOsGroupedShapes.VerticalMiddle,
                                    color = if (activeNight.verified) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                ) {
                                    Text(
                                        text = if (activeNight.verified) "VERIFIED" else "ESTIMATE",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (activeNight.verified) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (!activeNight.verified) {
                                    Button(
                                        onClick = { onConfirmNight(activeNight.id) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            modifier = Modifier.padding(end = 6.dp)
                                        )
                                        Text("Confirm")
                                    }
                                }

                                OutlinedButton(
                                    onClick = { onOpenEditor(activeNight) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.padding(end = 6.dp)
                                    )
                                    Text("Edit")
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "No primary sleep estimate recorded for ${uiState.selectedDate.ifEmpty { "this night" }}.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (uiState.selectedDate.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { onOpenEditorForDate(uiState.selectedDate) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.padding(end = 6.dp)
                                    )
                                    Text("Log / Edit Sleep")
                                }
                            }
                        }
                    }
                }
            }

            // 4. 7-Day Weekly Bar Chart
            item(key = "hdr_weekly_sleep") {
                SectionHeader("LAST 7 NIGHTS")
            }

            item(key = "weekly_sleep_chart") {
                Surface(
                    shape = LifeOsGroupedShapes.SingleItem,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    WeeklyBarChart(
                        days = uiState.weeklyBars,
                        selectedDate = uiState.selectedDate,
                        onSelectDate = onSelectDate,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            }

            // 5. Nap candidates for selected date
            if (uiState.naps.isNotEmpty()) {
                item(key = "hdr_naps") {
                    SectionHeader("NAP CANDIDATES (${uiState.naps.size})")
                }
                itemsIndexed(
                    items = uiState.naps,
                    key = { _, nap -> "nap_${nap.id}" }
                ) { index, nap ->
                    Surface(
                        shape = groupedShapeFor(index, uiState.naps.size),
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
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${nap.bedLabel} – ${nap.wakeLabel}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Nap candidate • ${nap.confidenceLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = nap.durationLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // 6. Recent nights list
            if (uiState.recentNights.isNotEmpty()) {
                item(key = "hdr_recent_nights") {
                    SectionHeader("RECENT NIGHTS")
                }
                itemsIndexed(
                    items = uiState.recentNights,
                    key = { _, night -> "night_${night.nightDate}_${night.id}" }
                ) { index, night ->
                    Surface(
                        shape = groupedShapeFor(index, uiState.recentNights.size),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenEditor(night) }
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = LifeOsDimens.ListTileHorizontalPadding,
                                vertical = LifeOsDimens.ListTileVerticalPadding
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${night.nightDate} • ${night.durationLabel}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${night.bedLabel} – ${night.wakeLabel} • ${night.confidenceLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = if (night.verified) "Verified" else "Estimate",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (night.verified) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    val editDate = uiState.editingDateOverride ?: uiState.editingNight?.nightDate
    if (editDate != null && (uiState.editingNight != null || uiState.editingDateOverride != null)) {
        SleepEditDialog(
            nightDate = editDate,
            initialNight = uiState.editingNight,
            onDismiss = onDismissEditor,
            onSave = onSaveEdit
        )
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

private fun groupedShapeFor(index: Int, total: Int): Shape = when {
    total <= 1 -> LifeOsGroupedShapes.SingleItem
    index == 0 -> LifeOsGroupedShapes.VerticalTop
    index == total - 1 -> LifeOsGroupedShapes.VerticalBottom
    else -> LifeOsGroupedShapes.VerticalMiddle
}
