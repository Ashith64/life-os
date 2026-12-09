package app.lifeos.spikeb.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lifeos.spikeb.domain.PendingIntentMode
import app.lifeos.spikeb.domain.ReceiverHandoffMode
import app.lifeos.spikeb.domain.SleepLogStore

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpikeBScreen(
    uiState: SpikeBUiState,
    snackbarHostState: SnackbarHostState,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onSelectPendingIntentMode: (PendingIntentMode) -> Unit,
    onSelectHandoffMode: (ReceiverHandoffMode) -> Unit,
    onRegister: () -> Unit,
    onUnregister: () -> Unit,
    onRefreshLogs: () -> Unit,
    onCopyLog: () -> Unit,
    onSaveTxt: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Life OS — Spike B (Sleep API)") }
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
            if (uiState.isBusy) {
                item(key = "busy_indicator") {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            if (!uiState.hasPermission) {
                item(key = "permission_card") {
                    PermissionRequiredCard(
                        onRequestPermission = onRequestPermission,
                        onOpenAppSettings = onOpenAppSettings
                    )
                }
            }

            item(key = "battery_reminder") {
                BatteryReminderBanner(onOpenAppSettings = onOpenAppSettings)
            }

            item(key = "registration_controls") {
                RegistrationControlsCard(
                    hasPermission = uiState.hasPermission,
                    isRegistered = uiState.isRegistered,
                    pendingIntentMode = uiState.pendingIntentMode,
                    handoffMode = uiState.handoffMode,
                    isBusy = uiState.isBusy,
                    statusMessage = uiState.statusMessage,
                    onSelectPendingIntentMode = onSelectPendingIntentMode,
                    onSelectHandoffMode = onSelectHandoffMode,
                    onRegister = onRegister,
                    onUnregister = onUnregister
                )
            }

            item(key = "log_actions") {
                LogActionsCard(
                    lineCount = uiState.last50Lines.size,
                    isBusy = uiState.isBusy,
                    onRefreshLogs = onRefreshLogs,
                    onCopyLog = onCopyLog,
                    onSaveTxt = onSaveTxt,
                    onClearLogs = onClearLogs
                )
            }

            if (uiState.last50Lines.isEmpty()) {
                item(key = "log_empty") {
                    Text(
                        text = "No sleep log entries yet. Tap Register and wait ~10-20 minutes for the first SLEEP_CLASSIFY event.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            } else {
                items(
                    items = uiState.last50Lines,
                    key = { it.index }
                ) { line ->
                    LogLineRow(line = line)
                }
            }
        }
    }
}

@Composable
private fun PermissionRequiredCard(
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit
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
                text = "Physical Activity Permission Required",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Text(
                text = "Grant ACTIVITY_RECOGNITION so Google Play services can deliver SleepSegmentEvent and SleepClassifyEvent updates.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = onRequestPermission) {
                    Text("Grant Activity Recognition")
                }
                OutlinedButton(onClick = onOpenAppSettings) {
                    Text("App Settings")
                }
            }
        }
    }
}

@Composable
private fun BatteryReminderBanner(
    onOpenAppSettings: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Samsung M35 5G — 2-Night Battery Setup",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text = "Set Battery to Unrestricted and exclude Life OS Spike B from Sleeping / Deep sleeping apps before the overnight test.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            OutlinedButton(onClick = onOpenAppSettings) {
                Text("Open App Info")
            }
        }
    }
}

@Composable
private fun RegistrationControlsCard(
    hasPermission: Boolean,
    isRegistered: Boolean,
    pendingIntentMode: PendingIntentMode,
    handoffMode: ReceiverHandoffMode,
    isBusy: Boolean,
    statusMessage: String?,
    onSelectPendingIntentMode: (PendingIntentMode) -> Unit,
    onSelectHandoffMode: (ReceiverHandoffMode) -> Unit,
    onRegister: () -> Unit,
    onUnregister: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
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
                    text = "Sleep API Registration",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                RegistrationBadge(isRegistered = isRegistered)
            }

            Text(
                text = "PendingIntent Flag",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PendingIntentMode.entries.forEach { mode ->
                    FilterChip(
                        selected = pendingIntentMode == mode,
                        onClick = { onSelectPendingIntentMode(mode) },
                        enabled = !isBusy,
                        label = { Text(mode.label) }
                    )
                }
            }

            Text(
                text = "Receiver Handoff Mode",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReceiverHandoffMode.entries.forEach { mode ->
                    FilterChip(
                        selected = handoffMode == mode,
                        onClick = { onSelectHandoffMode(mode) },
                        enabled = !isBusy,
                        label = { Text(mode.label) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onRegister,
                    enabled = hasPermission && !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Register")
                }
                OutlinedButton(
                    onClick = onUnregister,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Unregister")
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun RegistrationBadge(isRegistered: Boolean) {
    val containerColor = if (isRegistered) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (isRegistered) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = if (isRegistered) "REGISTERED" else "NOT REGISTERED",
            color = contentColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun LogActionsCard(
    lineCount: Int,
    isBusy: Boolean,
    onRefreshLogs: () -> Unit,
    onCopyLog: () -> Unit,
    onSaveTxt: () -> Unit,
    onClearLogs: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Last ${SleepLogStore.DEFAULT_TAIL_LIMIT} Lines ($lineCount shown, oldest -> newest)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onRefreshLogs,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Refresh")
                }
                OutlinedButton(
                    onClick = onCopyLog,
                    enabled = lineCount > 0 && !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Copy Log")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSaveTxt,
                    enabled = lineCount > 0 && !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save .txt")
                }
                OutlinedButton(
                    onClick = onClearLogs,
                    enabled = lineCount > 0 && !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Clear")
                }
            }
        }
    }
}

@Composable
private fun LogLineRow(line: IndexedLogLine) {
    val containerColor = when {
        line.text.contains("SLEEP_SEGMENT") -> MaterialTheme.colorScheme.primaryContainer
        line.text.contains("EMPTY_INTENT_RECEIVED") ||
            line.text.contains("REGISTER_ERROR") ||
            line.text.contains("UNREGISTER_ERROR") -> MaterialTheme.colorScheme.errorContainer
        line.text.contains("SLEEP_CLASSIFY") -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = when {
        line.text.contains("SLEEP_SEGMENT") -> MaterialTheme.colorScheme.onPrimaryContainer
        line.text.contains("EMPTY_INTENT_RECEIVED") ||
            line.text.contains("REGISTER_ERROR") ||
            line.text.contains("UNREGISTER_ERROR") -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = line.text,
            color = contentColor,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}
