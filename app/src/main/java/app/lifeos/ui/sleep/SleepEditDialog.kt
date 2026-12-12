package app.lifeos.ui.sleep

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.lifeos.ui.components.LifeOsFormatters
import app.lifeos.ui.theme.LifeOsColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val STEP_MINUTES = 15L
private const val STEP_MS = STEP_MINUTES * 60_000L

@Composable
fun SleepEditDialog(
    nightDate: String,
    initialNight: SleepNightDisplayItem?,
    onDismiss: () -> Unit,
    onSave: (nightDate: String, bedTs: Long, wakeTs: Long, quality: Int?) -> Unit
) {
    val zone = remember { ZoneId.systemDefault() }
    val defaults = remember(nightDate, initialNight, zone) {
        if (initialNight != null) {
            initialNight.bedTs to initialNight.wakeTs
        } else {
            val date = LocalDate.parse(nightDate)
            val defaultBed = date.minusDays(1)
                .atTime(23, 0)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
            val defaultWake = date
                .atTime(7, 0)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
            defaultBed to defaultWake
        }
    }

    var bedTs by remember(nightDate, initialNight) { mutableStateOf(defaults.first) }
    var wakeTs by remember(nightDate, initialNight) { mutableStateOf(defaults.second) }
    var quality by remember(nightDate, initialNight) { mutableStateOf(initialNight?.quality) }

    val isValidRange = wakeTs > bedTs
    val durationLabel = if (isValidRange) {
        formatSleepDuration(wakeTs - bedTs)
    } else {
        "Invalid range"
    }
    val isConfirmingAuto = initialNight != null && !initialNight.verified

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = LifeOsColors.SurfaceCard,
            border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isConfirmingAuto) "Confirm Morning Sleep" else "Edit Sleep",
                        color = LifeOsColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = LifeOsFormatters.formatDisplayDate(nightDate),
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = LifeOsColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }

                TimeStepperCard(
                    label = "Bedtime",
                    formattedValue = formatDateTime(bedTs, zone),
                    onStepBack = { bedTs -= STEP_MS },
                    onStepForward = { bedTs += STEP_MS }
                )

                TimeStepperCard(
                    label = "Wake time",
                    formattedValue = formatDateTime(wakeTs, zone),
                    onStepBack = { wakeTs -= STEP_MS },
                    onStepForward = { wakeTs += STEP_MS }
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF0E131D),
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Total duration",
                            color = LifeOsColors.TextSecondary,
                            fontSize = 12.sp
                        )
                        Text(
                            text = durationLabel,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            color = if (isValidRange) LifeOsColors.Cyan else LifeOsColors.Coral,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Sleep Quality 1..5 Rating
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SLEEP QUALITY",
                            color = LifeOsColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = quality?.let { "$it/5 • ${sleepQualityLabel(it)}" } ?: "Tap to rate",
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            color = quality?.let { sleepQualityColor(it) } ?: LifeOsColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        (1..5).forEach { value ->
                            val selected = quality == value
                            val filled = quality != null && value <= (quality ?: 0)
                            val tone = sleepQualityColor(quality ?: value)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when {
                                            selected -> tone
                                            filled -> tone.copy(alpha = 0.35f)
                                            else -> Color(0xFF0E131D)
                                        }
                                    )
                                    .clickable {
                                        quality = if (quality == value) null else value
                                    }
                            ) {
                                Text(
                                    text = value.toString(),
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    color = if (selected || filled) Color.Black else LifeOsColors.TextSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = LifeOsColors.TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onSave(nightDate, bedTs, wakeTs, quality) },
                        enabled = isValidRange,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LifeOsColors.Cyan,
                            contentColor = Color.Black,
                            disabledContainerColor = LifeOsColors.TrackSurface,
                            disabledContentColor = LifeOsColors.TextSecondary
                        )
                    ) {
                        Text(
                            text = if (isConfirmingAuto) "Confirm Sleep" else "Save",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeStepperCard(
    label: String,
    formattedValue: String,
    onStepBack: () -> Unit,
    onStepForward: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0E131D),
        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "$label (±15m)",
                    color = LifeOsColors.TextSecondary,
                    fontSize = 11.sp
                )
                Text(
                    text = formattedValue,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    color = LifeOsColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = CircleShape,
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onStepBack)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Earlier $label",
                            tint = LifeOsColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onStepForward)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Later $label",
                            tint = LifeOsColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

internal fun sleepQualityLabel(value: Int): String = when (value) {
    1 -> "Restless"
    2 -> "Poor"
    3 -> "Fair"
    4 -> "Good"
    else -> "Great"
}

internal fun sleepQualityColor(value: Int): Color = when (value) {
    1 -> LifeOsColors.Coral
    2 -> LifeOsColors.Amber
    3 -> LifeOsColors.Gold
    4 -> LifeOsColors.Cyan
    else -> LifeOsColors.Emerald
}

private fun formatDateTime(tsUtc: Long, zone: ZoneId): String =
    Instant.ofEpochMilli(tsUtc)
        .atZone(zone)
        .format(DATE_TIME_FORMATTER)

private val DATE_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE h:mm a", Locale.US)
