package app.lifeos.ui.sleep

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifeos.ui.components.ObsidianSplineChart
import app.lifeos.ui.components.SleepWindowTimeline
import app.lifeos.ui.theme.LifeOsColors
import app.lifeos.ui.theme.pressScaleClickable
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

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

    val consistencyStats = remember(uiState.recentNights) {
        computeSleepConsistencyStats(uiState.recentNights)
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Editorial Header matching Stitch Sleep & Recovery
            item(key = "sleep_header", contentType = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "BIOMETRICS",
                            style = MaterialTheme.typography.labelSmall,
                            color = LifeOsColors.Cyan
                        )
                        Text(
                            text = "Sleep & Recovery",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = LifeOsColors.TextPrimary
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = LifeOsColors.SurfaceCard,
                        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                        modifier = Modifier.size(40.dp)
                    ) {
                        IconButton(
                            onClick = onRefreshToday,
                            enabled = !uiState.isRecomputing
                        ) {
                            if (uiState.isRecomputing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = LifeOsColors.Cyan
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Recompute sleep",
                                    tint = LifeOsColors.Cyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. 7-Day Circular Pill Ribbon
            if (uiState.weeklyBars.isNotEmpty()) {
                item(key = "day_ribbon", contentType = "ribbon") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        uiState.weeklyBars.forEach { day ->
                            val selected = day.localDate == uiState.selectedDate
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) LifeOsColors.Cyan else LifeOsColors.SurfaceCard
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) {
                                            LifeOsColors.Cyan
                                        } else {
                                            LifeOsColors.HairlineBorder
                                        },
                                        shape = CircleShape
                                    )
                                    .pressScaleClickable { onSelectDate(day.localDate) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = day.shortLabel.take(3),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) Color.Black else LifeOsColors.TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // 3. Ambient Cyan Hero Card with Sleep Window Timeline & AnimatedContent
            item(key = "sleep_hero", contentType = "hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFF0A1B2A),
                                    LifeOsColors.SurfaceCard
                                )
                            )
                        )
                        .border(
                            1.dp,
                            LifeOsColors.Cyan.copy(alpha = 0.22f),
                            RoundedCornerShape(24.dp)
                        )
                        .padding(20.dp)
                ) {
                    AnimatedContent(
                        targetState = activeNight,
                        transitionSpec = {
                            fadeIn(tween(220, easing = FastOutSlowInEasing))
                                .togetherWith(fadeOut(tween(150)))
                        },
                        label = "sleepHeroDay"
                    ) { night ->
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Total Sleep Duration",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LifeOsColors.TextSecondary
                                )

                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (night?.verified == true) {
                                        LifeOsColors.Emerald.copy(alpha = 0.14f)
                                    } else {
                                        LifeOsColors.Cyan.copy(alpha = 0.12f)
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (night?.verified == true) {
                                            LifeOsColors.Emerald.copy(alpha = 0.4f)
                                        } else {
                                            LifeOsColors.Cyan.copy(alpha = 0.35f)
                                        }
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (night?.verified == true) {
                                                        LifeOsColors.Emerald
                                                    } else {
                                                        LifeOsColors.Cyan
                                                    }
                                                )
                                        )
                                        Text(
                                            text = when {
                                                night == null -> "No log"
                                                night.verified -> "Verified"
                                                else -> "${(night.confidence * 100f).roundToInt()}% est"
                                            },
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = if (night?.verified == true) {
                                                LifeOsColors.Emerald
                                            } else {
                                                LifeOsColors.Cyan
                                            }
                                        )
                                    }
                                }
                            }

                            Text(
                                text = night?.durationLabel ?: "No sleep logged",
                                fontSize = if (night != null) 38.sp else 24.sp,
                                lineHeight = 42.sp,
                                fontWeight = FontWeight.Bold,
                                color = LifeOsColors.TextPrimary,
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontFeatureSettings = "tnum"
                                )
                            )

                            if (night != null) {
                                SleepWindowTimeline(
                                    bedLabel = night.bedLabel,
                                    wakeLabel = night.wakeLabel,
                                    durationMs = night.durationMs
                                )
                            } else {
                                Text(
                                    text = "Tap Adjust Window below to log bedtime and wake time.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LifeOsColors.TextSecondary
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (night != null && !night.verified) {
                                    Button(
                                        onClick = { onConfirmNight(night) },
                                        shape = RoundedCornerShape(50),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = LifeOsColors.Cyan,
                                            contentColor = Color.Black
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(46.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Confirm", fontWeight = FontWeight.SemiBold)
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        if (night != null) {
                                            onOpenEditor(night)
                                        } else {
                                            val dateToEdit = uiState.selectedDate.ifEmpty { uiState.todayDate }
                                            if (dateToEdit.isNotEmpty()) {
                                                onOpenEditorForDate(dateToEdit)
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                        tint = LifeOsColors.Cyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Adjust Window",
                                        color = LifeOsColors.TextPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. 7-Night Cyan/Indigo Spline Card
            if (uiState.weeklyBars.isNotEmpty()) {
                item(key = "sleep_spline_card", contentType = "chart") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = LifeOsColors.SurfaceCard,
                        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "7-Night Trend",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = LifeOsColors.TextPrimary
                                    )
                                    Text(
                                        text = "Duration vs. 8h target",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LifeOsColors.TextSecondary
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = LifeOsColors.SurfaceElevated,
                                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder)
                                ) {
                                    Text(
                                        text = "--- 8h Goal",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LifeOsColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            ObsidianSplineChart(
                                days = uiState.weeklyBars,
                                selectedDate = uiState.selectedDate,
                                lineStartColor = LifeOsColors.Indigo,
                                lineEndColor = LifeOsColors.Cyan,
                                targetDurationMs = targetSleepMs,
                                onSelectDate = onSelectDate,
                                chartHeight = 152.dp
                            )
                        }
                    }
                }
            }

            // 5. Bottom 2-Column Consistency & Avg Bedtime Cards
            item(key = "sleep_stats_row", contentType = "stats") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = LifeOsColors.SurfaceCard,
                        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Consistency",
                                style = MaterialTheme.typography.labelSmall,
                                color = LifeOsColors.TextSecondary
                            )
                            Text(
                                text = consistencyStats.consistencyPctLabel,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                fontWeight = FontWeight.Bold,
                                color = LifeOsColors.TextPrimary
                            )
                            Text(
                                text = consistencyStats.verifiedSummary,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = LifeOsColors.Cyan
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = LifeOsColors.SurfaceCard,
                        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Avg Bedtime",
                                style = MaterialTheme.typography.labelSmall,
                                color = LifeOsColors.TextSecondary
                            )
                            Text(
                                text = consistencyStats.avgBedtimeLabel,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                fontWeight = FontWeight.Bold,
                                color = LifeOsColors.TextPrimary
                            )
                            Text(
                                text = "Across ${uiState.recentNights.size} nights",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = LifeOsColors.TextSecondary
                            )
                        }
                    }
                }
            }

            // 6. Daytime Naps if any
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
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NightsStay,
                                    contentDescription = null,
                                    tint = LifeOsColors.Cyan,
                                    modifier = Modifier.size(16.dp)
                                )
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
                            }
                            Text(
                                text = nap.durationLabel,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = LifeOsColors.Cyan
                            )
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

private data class SleepConsistencyStats(
    val consistencyPctLabel: String,
    val verifiedSummary: String,
    val avgBedtimeLabel: String
)

private fun computeSleepConsistencyStats(nights: List<SleepNightDisplayItem>): SleepConsistencyStats {
    if (nights.isEmpty()) {
        return SleepConsistencyStats("—", "No nights logged", "—")
    }
    val nights7hPlus = nights.count { it.durationMs >= 7L * 60L * 60L * 1_000L }
    val pct = ((nights7hPlus.toFloat() / nights.size.toFloat()) * 100f).roundToInt()
    val verifiedCount = nights.count { it.verified }

    // Circular bedtime average around midnight (offset -12h..+12h around 00:00)
    val zone = ZoneId.systemDefault()
    val shiftedMins = nights.map { item ->
        val t = Instant.ofEpochMilli(item.bedTs).atZone(zone).toLocalTime()
        val mins = t.hour * 60 + t.minute
        if (mins >= 12 * 60) mins - 24 * 60 else mins
    }
    val meanShifted = shiftedMins.average().roundToInt()
    val normMins = ((meanShifted % (24 * 60)) + 24 * 60) % (24 * 60)
    val avgBed = String.format(Locale.US, "%02d:%02d", normMins / 60, normMins % 60)

    return SleepConsistencyStats(
        consistencyPctLabel = "$pct%",
        verifiedSummary = "$verifiedCount/${nights.size} verified",
        avgBedtimeLabel = avgBed
    )
}
