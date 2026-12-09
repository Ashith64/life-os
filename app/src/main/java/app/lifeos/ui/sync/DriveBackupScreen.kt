package app.lifeos.ui.sync

import android.accounts.Account
import android.accounts.AccountManager
import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lifeos.sync.DriveRestoreSummary
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.LifeOsGroupedShapes
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriveBackupScreen(
    uiState: DriveBackupUiState,
    onConnectDrive: () -> Unit,
    onConnectWithAccount: (Account) -> Unit,
    onConsentResult: (Int, Intent?) -> Unit,
    onConsumeConsentIntent: () -> Unit,
    onDisconnectDrive: () -> Unit,
    onSyncNow: () -> Unit,
    onRestoreFromDrive: () -> Unit,
    onUnlockAndResumeRestore: (String, Boolean) -> Unit = { _, _ -> },
    onDismissEncryptionUnlock: () -> Unit = {},
    onDismissStatusMessage: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showRestoreDialog by remember { mutableStateOf(false) }
    var showDisconnectDialog by remember { mutableStateOf(false) }
    var unlockSecret by remember { mutableStateOf("") }
    var usePassphraseUnlock by remember { mutableStateOf(false) }

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        onConsentResult(activityResult.resultCode, activityResult.data)
    }

    val directConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        onConsentResult(activityResult.resultCode, activityResult.data)
    }

    val accountPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        if (activityResult.resultCode == Activity.RESULT_OK) {
            val data = activityResult.data
            val accountName = data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
            val accountType = data?.getStringExtra(AccountManager.KEY_ACCOUNT_TYPE) ?: "com.google"
            if (!accountName.isNullOrBlank()) {
                onConnectWithAccount(Account(accountName, accountType))
            }
        }
    }

    LaunchedEffect(uiState.pendingDirectConsentIntent, uiState.pendingConsentIntent) {
        val directIntent = uiState.pendingDirectConsentIntent
        if (directIntent != null) {
            onConsumeConsentIntent()
            directConsentLauncher.launch(directIntent)
            return@LaunchedEffect
        }
        val pendingIntent = uiState.pendingConsentIntent ?: return@LaunchedEffect
        onConsumeConsentIntent()
        val request = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
        consentLauncher.launch(request)
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = "Google Drive Backup",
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
            if (!uiState.statusMessage.isNullOrBlank()) {
                item(key = "status_banner") {
                    StatusBannerCard(
                        message = uiState.statusMessage,
                        onDismiss = onDismissStatusMessage
                    )
                }
            }

            item(key = "section_drive") {
                Text(
                    text = "BACKUP & RECOVERY",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp, bottom = 8.dp, start = 4.dp)
                )
            }

            item(key = "card_connection") {
                ConnectionCard(
                    connected = uiState.driveConnected,
                    selectedAccountName = uiState.selectedAccountName,
                    isBusy = uiState.isBusy,
                    onConnect = onConnectDrive,
                    onChooseAccount = {
                        val pickerIntent = AccountManager.newChooseAccountIntent(
                            null,
                            null,
                            arrayOf("com.google"),
                            null,
                            null,
                            null,
                            null
                        )
                        accountPickerLauncher.launch(pickerIntent)
                    },
                    onRequestDisconnect = { showDisconnectDialog = true }
                )
            }

            item(key = "card_sync_status") {
                SyncStatusCard(
                    connected = uiState.driveConnected,
                    isBusy = uiState.isBusy,
                    lastSyncFormatted = uiState.lastSyncFormatted,
                    pendingUploadsCount = uiState.pendingUploadsCount,
                    pendingDeletesCount = uiState.pendingDeletesCount,
                    lastError = uiState.lastError,
                    onSyncNow = onSyncNow
                )
            }

            item(key = "card_storage_meter") {
                StorageMeterCard(
                    connected = uiState.driveConnected,
                    usedBytes = uiState.usedBytes,
                    limitBytes = uiState.limitBytes,
                    usageFraction = uiState.storageUsageFraction
                )
            }

            item(key = "card_restore") {
                RestoreCard(
                    isBusy = uiState.isBusy,
                    lastRestoreSummary = uiState.lastRestoreSummary,
                    onRequestRestore = { showRestoreDialog = true }
                )
            }
        }
    }

    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            title = { Text("Restore from Google Drive?") },
            text = {
                Text(
                    "Life OS will download your LifeLog folder from Google Drive, " +
                        "restore missing events, tasks, journal entries, sleep nights, " +
                        "and attachments locally, and rebuild daily rollups. Existing " +
                        "local records are preserved."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestoreDialog = false
                        onRestoreFromDrive()
                    }
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showDisconnectDialog) {
        AlertDialog(
            onDismissRequest = { showDisconnectDialog = false },
            title = { Text("Disconnect Google Drive?") },
            text = {
                Text(
                    "Automatic backups will stop and Drive access will be revoked. " +
                        "Your local data and any existing LifeLog backup already in Drive " +
                        "will remain untouched."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectDialog = false
                        onDisconnectDrive()
                    }
                ) {
                    Text("Disconnect")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (uiState.needsEncryptionUnlock) {
        val effectiveUsePassphrase = usePassphraseUnlock && uiState.hasPassphraseUnlockOption
        AlertDialog(
            onDismissRequest = {
                unlockSecret = ""
                usePassphraseUnlock = false
                onDismissEncryptionUnlock()
            },
            title = { Text("Decrypt Drive Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (!uiState.unlockFingerprintPrefix.isNullOrBlank()) {
                            "Backup key fingerprint: ${uiState.unlockFingerprintPrefix}"
                        } else {
                            "This backup is encrypted. Provide your recovery key to decrypt."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )

                    if (uiState.hasPassphraseUnlockOption) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !effectiveUsePassphrase,
                                onClick = {
                                    usePassphraseUnlock = false
                                    unlockSecret = ""
                                },
                                label = { Text("24-Word Phrase") }
                            )
                            FilterChip(
                                selected = effectiveUsePassphrase,
                                onClick = {
                                    usePassphraseUnlock = true
                                    unlockSecret = ""
                                },
                                label = { Text("Passphrase") }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = unlockSecret,
                        onValueChange = { unlockSecret = it },
                        label = {
                            Text(
                                if (effectiveUsePassphrase) {
                                    "Recovery passphrase"
                                } else {
                                    "24-word BIP-39 phrase"
                                }
                            )
                        },
                        singleLine = effectiveUsePassphrase,
                        minLines = if (effectiveUsePassphrase) 1 else 3,
                        visualTransformation = if (effectiveUsePassphrase) {
                            PasswordVisualTransformation()
                        } else {
                            VisualTransformation.None
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (effectiveUsePassphrase) {
                                KeyboardType.Password
                            } else {
                                KeyboardType.Text
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val secret = unlockSecret
                        unlockSecret = ""
                        usePassphraseUnlock = false
                        onUnlockAndResumeRestore(secret, effectiveUsePassphrase)
                    },
                    enabled = unlockSecret.isNotBlank() && !uiState.isBusy
                ) {
                    Text("Unlock & Restore")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        unlockSecret = ""
                        usePassphraseUnlock = false
                        onDismissEncryptionUnlock()
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun StatusBannerCard(
    message: String,
    onDismiss: () -> Unit
) {
    Surface(
        shape = LifeOsGroupedShapes.SingleItem,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier.padding(
                start = LifeOsDimens.ListTileHorizontalPadding,
                top = 8.dp,
                bottom = 8.dp,
                end = 4.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}

@Composable
private fun ConnectionCard(
    connected: Boolean,
    selectedAccountName: String?,
    isBusy: Boolean,
    onConnect: () -> Unit,
    onChooseAccount: () -> Unit,
    onRequestDisconnect: () -> Unit
) {
    Surface(
        shape = LifeOsGroupedShapes.VerticalTop,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = if (connected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = if (connected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Google Drive Account",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            connected && !selectedAccountName.isNullOrBlank() ->
                                "Connected ($selectedAccountName)"
                            connected -> "Connected to LifeLog folder"
                            !selectedAccountName.isNullOrBlank() ->
                                "Selected: $selectedAccountName"
                            else -> "Not connected"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = LifeOsGroupedShapes.VerticalMiddle,
                    color = if (connected) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Text(
                        text = if (connected) "CONNECTED" else "OFF",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (connected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Text(
                text = "Uses the non-sensitive drive.file scope. Life OS can only access " +
                    "the LifeLog backup folder it creates and never reads your other Drive files.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (connected) {
                OutlinedButton(
                    onClick = onRequestDisconnect,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Disconnect")
                }
            } else {
                Button(
                    onClick = onConnect,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Connect Google Drive")
                }
                OutlinedButton(
                    onClick = onChooseAccount,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Choose Google Account")
                }
            }
        }
    }
}

@Composable
private fun SyncStatusCard(
    connected: Boolean,
    isBusy: Boolean,
    lastSyncFormatted: String,
    pendingUploadsCount: Int,
    pendingDeletesCount: Int,
    lastError: String?,
    onSyncNow: () -> Unit
) {
    Surface(
        shape = LifeOsGroupedShapes.VerticalMiddle,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudSync,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sync Status",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Last successful backup: $lastSyncFormatted",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Pending uploads: $pendingUploadsCount",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Pending deletes: $pendingDeletesCount",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = "Automatic backups run on unmetered Wi-Fi while charging. " +
                    "Only files whose content hash changed are uploaded.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!lastError.isNullOrBlank()) {
                Surface(
                    shape = LifeOsGroupedShapes.VerticalMiddle,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = lastError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            if (isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Button(
                onClick = onSyncNow,
                enabled = connected && !isBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Sync now")
            }
        }
    }
}

@Composable
private fun StorageMeterCard(
    connected: Boolean,
    usedBytes: Long,
    limitBytes: Long,
    usageFraction: Float
) {
    Surface(
        shape = LifeOsGroupedShapes.VerticalMiddle,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Storage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Drive Storage",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (connected) {
                            "${formatGigabytes(usedBytes)} of ${formatGigabytes(limitBytes)} used"
                        } else {
                            "Connect and sync to view your 15 GB Drive quota"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LinearProgressIndicator(
                progress = { if (connected) usageFraction else 0f },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun RestoreCard(
    isBusy: Boolean,
    lastRestoreSummary: DriveRestoreSummary?,
    onRequestRestore: () -> Unit
) {
    Surface(
        shape = LifeOsGroupedShapes.VerticalBottom,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Restore from Drive",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Rebuild the local database and media files from your LifeLog folder.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (lastRestoreSummary != null) {
                Surface(
                    shape = LifeOsGroupedShapes.VerticalMiddle,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Last restore: ${lastRestoreSummary.daysRestored} day(s), " +
                            "${lastRestoreSummary.eventsRestored} events, " +
                            "${lastRestoreSummary.tasksRestored} tasks, " +
                            "${lastRestoreSummary.journalEntriesRestored} journal entries, " +
                            "${lastRestoreSummary.sleepNightsRestored} sleep nights, " +
                            "${lastRestoreSummary.attachmentsRestored} attachments.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            OutlinedButton(
                onClick = onRequestRestore,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Restore from Drive")
            }
        }
    }
}

private fun formatGigabytes(bytes: Long): String {
    val gb = bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0 * 1024.0)
    return String.format(Locale.US, "%.2f GB", gb)
}
