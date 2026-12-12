package app.lifeos.ui.sleep

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lifeos.ui.components.ObsidianSplineChart
import app.lifeos.ui.components.SleepArcGauge
import app.lifeos.ui.theme.LifeOsColors
import app.lifeos.ui.theme.pressScaleClickable

@Composable
fun SleepScreen(
    uiState: SleepUiState,
    onSelectDate: (String) -> Unit,
    onRefreshToday: () -> Unit,
    onConfirmNight: (SleepNightDisplayItem) -> Unit,
    onOpenEditor: (SleepNightDisplayItem) -> Unit,
    onOpenEditorForDate: (String) -> Unit,
    onDismissEditor: () -> Unit,
    onSaveEdit: (String, Long, Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeNight = uiState.primaryNight
    val targetSleepMs = 8L * 60L * 60L * 1_000L
    val arcProgress = remember(activeNight?.durationMs) {
        ((activeNight?.durationMs ?: 0L).toFloat() / targetSleepMs.toFloat()).coerceIn(0f, 1f)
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
            item(key = "sleep_header", contentType = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Sleep & Recovery",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = LifeOsColors.TextPrimary
                        )
                        Text(
                            text = uiState.selectedDate.ifEmpty { uiState.todayDate },
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = LifeOsColors.TextSecondary
                        )
                    }

                    IconButton(
                        onClick = onRefreshToday,
                        enabled = !uiState.isRecomputing
                    ) {
                        if (uiState.isRecomputing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = LifeOsColors.Indigo
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Recompute sleep",
                                tint = LifeOsColors.TextSecondary
                            )
                        }
                    }
                }
            }

            // 2. Hero Arc Card
            item(key = "sleep_hero", contentType = "hero") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NightsStay,
                                    contentDescription = null,
                                    tint = LifeOsColors.Indigo,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "NIGHT SUMMARY",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LifeOsColors.TextSecondary
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (activeNight?.verified == true) {
                                    LifeOsColors.Emerald.copy(alpha = 0.14f)
                                } else {
                                    LifeOsColors.Indigo.copy(alpha = 0.14f)
                                }
                            ) {
                                Text(
                                    text = when {
                                        activeNight == null -> "No log"
                                        activeNight.verified -> "Confirmed"
                                        else -> "Passive est."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (activeNight?.verified == true) {
                                        LifeOsColors.Emerald
                                    } else {
                                        LifeOsColors.Violet
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        SleepArcGauge(
                            progress = arcProgress,
                            size = 152.dp,
                            strokeWidth = 12.dp,
                            startColor = LifeOsColors.Indigo,
                            endColor = LifeOsColors.Violet
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = activeNight?.durationLabel ?: "—",
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = LifeOsColors.TextPrimary
                                )
                                Text(
                                    text = activeNight?.let { "${it.bedLabel} – ${it.wakeLabel}" }
                                        ?: "No night detected",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = LifeOsColors.TextSecondary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (activeNight != null && !activeNight.verified) {
                                Button(
                                    onClick = { onConfirmNight(activeNight) },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = LifeOsColors.Indigo,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Confirm")
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    if (activeNight != null) {
                                        onOpenEditor(activeNight)
                                    } else {
                                        val dateToEdit = uiState.selectedDate.ifEmpty { uiState.todayDate }
                                        if (dateToEdit.isNotEmpty()) {
                                            onOpenEditorForDate(dateToEdit)
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    tint = LifeOsColors.TextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (activeNight != null) "Edit window" else "Log night",
                                    color = LifeOsColors.TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            // 3. 7-Day Sleep Spline Chart
            if (uiState.weeklyBars.isNotEmpty()) {
                item(key = "sleep_spline_card", contentType = "chart") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = LifeOsColors.SurfaceCard,
                        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "7-DAY SLEEP TREND",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LifeOsColors.TextSecondary
                                )
                                Text(
                                    text = activeNight?.durationLabel ?: "0m",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = LifeOsColors.Violet
                                )
                            }
                            ObsidianSplineChart(
                                days = uiState.weeklyBars,
                                selectedDate = uiState.selectedDate,
                                lineStartColor = LifeOsColors.Indigo,
                                lineEndColor = LifeOsColors.Violet,
                                targetDurationMs = targetSleepMs,
                                targetLabel = "8h goal",
                                onSelectDate = onSelectDate,
                                chartHeight = 152.dp
                            )
                        }
                    }
                }
            }

            // 4. Daytime Naps
            if (uiState.naps.isNotEmpty()) {
                item(key = "hdr_naps", contentType = "header") {
                    Text(
                        text = "DAYTIME NAPS",
                        style = MaterialTheme.typography.labelMedium,
                        color = LifeOsColors.TextSecondary,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                    )
                }
                items(
                    items = uiState.naps,
                    key = { "nap_${it.id}" },
                    contentType = { "nap_row" }
                ) { nap ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = LifeOsColors.SurfaceCard,
                        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressScaleClickable { onOpenEditor(nap) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "${nap.bedLabel} – ${nap.wakeLabel}",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = LifeOsColors.TextPrimary
                                )
                                Text(
                                    text = "Nap • ${nap.confidenceLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LifeOsColors.TextSecondary
                                )
                            }
                            Text(
                                text = nap.durationLabel,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = LifeOsColors.Violet
                            )
                        }
                    }
                }
            }

            // 5. Recent Nights
            if (uiState.recentNights.isNotEmpty()) {
                item(key = "hdr_recent", contentType = "header") {
                    Text(
                        text = "RECENT NIGHTS",
                        style = MaterialTheme.typography.labelMedium,
                        color = LifeOsColors.TextSecondary,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                    )
                }
                items(
                    items = uiState.recentNights,
                    key = { "night_${it.nightDate}_${it.id}" },
                    contentType = { "night_row" }
                ) { night ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = LifeOsColors.SurfaceCard,
                        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenEditor(night) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${night.nightDate} • ${night.durationLabel}",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = LifeOsColors.TextPrimary
                                )
                                Text(
                                    text = "${night.bedLabel} – ${night.wakeLabel} • ${night.confidenceLabel}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = LifeOsColors.TextSecondary
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(
                                        if (night.verified) {
                                            LifeOsColors.Emerald.copy(alpha = 0.14f)
                                        } else {
                                            LifeOsColors.TrackSurface
                                        }
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (night.verified) "Verified" else "Est.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (night.verified) {
                                        LifeOsColors.Emerald
                                    } else {
                                        LifeOsColors.TextSecondary
                                    }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "sleep_bottom_space") {
                Spacer(modifier = Modifier.height(12.dp))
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
