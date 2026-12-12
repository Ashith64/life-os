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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifeos.ui.components.LifeOsFormatters
import app.lifeos.ui.components.ObsidianSplineChart
import app.lifeos.ui.components.SleepWindowTimeline
import app.lifeos.ui.theme.LifeOsColors
import app.lifeos.ui.theme.pressScaleClickable
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

private data class SleepWindowTab(val days: Int, val label: String)
private val SLEEP_TABS = listOf(
    SleepWindowTab(7, "7D"),
    SleepWindowTab(30, "Monthly"),
    SleepWindowTab(365, "Yearly")
)

@Composable
fun SleepScreen(
    uiState: SleepUiState,
    onSelectDate: (String) -> Unit,
    onSelectWindowDays: (Int) -> Unit,
    onRefreshToday: () -> Unit,
    onConfirmNight: (SleepNightDisplayItem) -> Unit,
    onOpenEditor: (SleepNightDisplayItem) -> Unit,
    onOpenEditorForDate: (String) -> Unit,
    onDismissEditor: () -> Unit,
    onSaveEdit: (String, Long, Long, Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeNight = uiState.primaryNight
    val targetSleepMs = 8L * 60L * 60L * 1_000L

    val ribbonDays = remember(uiState.todayDate) {
        val anchor = runCatching { LocalDate.parse(uiState.todayDate) }.getOrNull() ?: LocalDate.now()
        List(7) { idx ->
            val d = anchor.minusDays((6 - idx).toLong())
            d.format(DateTimeFormatter.ISO_LOCAL_DATE) to d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
        }
    }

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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 82.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Header with Streak Pill
            item(key = "sleep_header", contentType = "header") {
                val sleepStreak = remember(uiState.weeklyBars) {
                    uiState.weeklyBars.asReversed()
                        .dropWhile { it.durationMs <= 0L }
                        .takeWhile { it.durationMs > 0L }
                        .size
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "BIOMETRICS • ${LifeOsFormatters.formatDisplayDate(uiState.selectedDate.ifEmpty { uiState.todayDate })}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = LifeOsColors.Cyan
                        )
                        Text(
                            text = "Sleep & Recovery",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = LifeOsColors.TextPrimary
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (sleepStreak > 0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = LifeOsColors.Gold.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, LifeOsColors.Gold.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "${sleepStreak}d streak",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold,
                                    color = LifeOsColors.Gold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = LifeOsColors.SurfaceCard,
                            border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                            modifier = Modifier.size(38.dp)
                        ) {
                            IconButton(
                                onClick = onRefreshToday,
                                enabled = !uiState.isRecomputing
                            ) {
                                if (uiState.isRecomputing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = LifeOsColors.Cyan
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Recompute sleep",
                                        tint = LifeOsColors.Cyan,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. 7-Day Circular Pill Ribbon
            item(key = "day_ribbon", contentType = "ribbon") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ribbonDays.forEach { (dateIso, dayShort) ->
                        val selected = dateIso == uiState.selectedDate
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
                                .pressScaleClickable { onSelectDate(dateIso) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = dayShort.take(3),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.Black else LifeOsColors.TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // 3. Calm OLED Hero Card with AM/PM Sleep Window & AnimatedContent
            item(key = "sleep_hero", contentType = "hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(LifeOsColors.SurfaceCard)
                        .border(
                            1.dp,
                            LifeOsColors.HairlineBorder,
                            RoundedCornerShape(22.dp)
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
                                night.quality?.let { q ->
                                    val qColor = sleepQualityColor(q)
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = qColor.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, qColor.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = "Sleep Quality: $q/5 • ${sleepQualityLabel(q)}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = qColor,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "Tap Edit Times below to log bedtime and wake time.",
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
                                        onClick = { onOpenEditor(night) },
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
                                        Text("Confirm & Rate", fontWeight = FontWeight.SemiBold)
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
                                        text = if (night != null) "Edit Times" else "Log Sleep",
                                        color = LifeOsColors.TextPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Multi-range Sleep Spline Card [7D | Monthly | Yearly]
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
                                        text = when (uiState.windowDays) {
                                            30 -> "30-Day Sleep Trend"
                                            365 -> "Yearly Sleep Average"
                                            else -> "7-Night Trend"
                                        },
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

                                Row(
                                    modifier = Modifier
                                        .background(LifeOsColors.SurfaceElevated, RoundedCornerShape(50))
                                        .padding(3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    SLEEP_TABS.forEach { tab ->
                                        val selected = uiState.windowDays == tab.days
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = if (selected) LifeOsColors.Cyan else Color.Transparent,
                                            modifier = Modifier.pressScaleClickable { onSelectWindowDays(tab.days) }
                                        ) {
                                            Text(
                                                text = tab.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) Color.Black else LifeOsColors.TextSecondary,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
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

            // 5. Proper Sleep Metrics Grid: Avg Bedtime (AM/PM), Avg Wakeup (AM/PM), Consistency
            item(key = "sleep_stats_row_1", contentType = "stats") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SleepMetricTile(
                        title = "Avg Bedtime",
                        value = consistencyStats.avgBedtimeLabel,
                        subtitle = "Regularity window",
                        accent = LifeOsColors.Cyan,
                        modifier = Modifier.weight(1f)
                    )
                    SleepMetricTile(
                        title = "Avg Wakeup",
                        value = consistencyStats.avgWakeLabel,
                        subtitle = "Morning rhythm",
                        accent = LifeOsColors.Emerald,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "sleep_stats_row_2", contentType = "stats") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SleepMetricTile(
                        title = "Consistency",
                        value = consistencyStats.consistencyPctLabel,
                        subtitle = consistencyStats.verifiedSummary,
                        accent = LifeOsColors.Cyan,
                        modifier = Modifier.weight(1f)
                    )
                    SleepMetricTile(
                        title = "Avg Duration",
                        value = consistencyStats.avgDurationLabel,
                        subtitle = "Across ${uiState.recentNights.size} nights",
                        accent = LifeOsColors.Indigo,
                        modifier = Modifier.weight(1f)
                    )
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
private fun SleepMetricTile(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier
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
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFeatureSettings = "tnum"
                ),
                fontWeight = FontWeight.Bold,
                color = LifeOsColors.TextPrimary,
                maxLines = 1
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum"
                ),
                color = accent,
                maxLines = 1
            )
        }
    }
}

private data class SleepConsistencyStats(
    val consistencyPctLabel: String,
    val verifiedSummary: String,
    val avgBedtimeLabel: String,
    val avgWakeLabel: String,
    val avgDurationLabel: String
)

private val AMPM_CLOCK_FORMAT = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

private fun computeSleepConsistencyStats(nights: List<SleepNightDisplayItem>): SleepConsistencyStats {
    if (nights.isEmpty()) {
        return SleepConsistencyStats("—", "No nights logged", "—", "—", "—")
    }
    val nights7hPlus = nights.count { it.durationMs >= 7L * 60L * 60L * 1_000L }
    val pct = ((nights7hPlus.toFloat() / nights.size.toFloat()) * 100f).roundToInt()
    val verifiedCount = nights.count { it.verified }
    val avgDurationMs = nights.map { it.durationMs }.average().toLong()

    val zone = ZoneId.systemDefault()
    val shiftedBedMins = nights.map { item ->
        val t = Instant.ofEpochMilli(item.bedTs).atZone(zone).toLocalTime()
        val mins = t.hour * 60 + t.minute
        if (mins >= 12 * 60) mins - 24 * 60 else mins
    }
    val meanBedNorm = ((shiftedBedMins.average().roundToInt() % (24 * 60)) + 24 * 60) % (24 * 60)
    val avgBed = LocalTime.of(meanBedNorm / 60, meanBedNorm % 60).format(AMPM_CLOCK_FORMAT)

    val wakeMins = nights.map { item ->
        val t = Instant.ofEpochMilli(item.wakeTs).atZone(zone).toLocalTime()
        t.hour * 60 + t.minute
    }
    val meanWakeNorm = (wakeMins.average().roundToInt() % (24 * 60)).coerceIn(0, 24 * 60 - 1)
    val avgWake = LocalTime.of(meanWakeNorm / 60, meanWakeNorm % 60).format(AMPM_CLOCK_FORMAT)

    return SleepConsistencyStats(
        consistencyPctLabel = "$pct%",
        verifiedSummary = "$verifiedCount/${nights.size} verified",
        avgBedtimeLabel = avgBed,
        avgWakeLabel = avgWake,
        avgDurationLabel = formatSleepDuration(avgDurationMs)
    )
}
