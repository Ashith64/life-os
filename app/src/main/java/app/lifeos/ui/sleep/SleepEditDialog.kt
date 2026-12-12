package app.lifeos.ui.sleep

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    onSave: (nightDate: String, bedTs: Long, wakeTs: Long) -> Unit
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

    val isValidRange = wakeTs > bedTs
    val durationLabel = if (isValidRange) {
        formatSleepDuration(wakeTs - bedTs)
    } else {
        "Invalid range"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LifeOsColors.SurfaceCard,
        title = {
            Text(
                text = "Edit Sleep (${LifeOsFormatters.formatDisplayDate(nightDate)})",
                color = LifeOsColors.TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TimeStepperRow(
                    label = "Bedtime",
                    formattedValue = formatDateTime(bedTs, zone),
                    onStepBack = { bedTs -= STEP_MS },
                    onStepForward = { bedTs += STEP_MS }
                )

                TimeStepperRow(
                    label = "Wake time",
                    formattedValue = formatDateTime(wakeTs, zone),
                    onStepBack = { wakeTs -= STEP_MS },
                    onStepForward = { wakeTs += STEP_MS }
                )

                Text(
                    text = if (isValidRange) {
                        "Total duration: $durationLabel"
                    } else {
                        "Wake time must be later than bedtime."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isValidRange) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(nightDate, bedTs, wakeTs) },
                enabled = isValidRange
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun TimeStepperRow(
    label: String,
    formattedValue: String,
    onStepBack: () -> Unit,
    onStepForward: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "$label (±15m)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onStepBack) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "Earlier $label"
                )
            }
            Text(
                text = formattedValue,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            IconButton(onClick = onStepForward) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Later $label"
                )
            }
        }
    }
}

private fun formatDateTime(tsUtc: Long, zone: ZoneId): String =
    Instant.ofEpochMilli(tsUtc)
        .atZone(zone)
        .format(DATE_TIME_FORMATTER)

private val DATE_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE h:mm a", Locale.US)
