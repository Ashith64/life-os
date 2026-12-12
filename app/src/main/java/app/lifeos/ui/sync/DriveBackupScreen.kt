package app.lifeos.ui.sync

import android.accounts.Account
import android.accounts.AccountManager
import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lifeos.ui.theme.LifeOsColors
import java.util.Locale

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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LifeOsColors.Canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Minimal Blue-Accented Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = LifeOsColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Text(
                    text = "Drive Backup",
                    color = LifeOsColors.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = if (uiState.driveConnected) {
                    LifeOsColors.Emerald.copy(alpha = 0.14f)
                } else {
                    LifeOsColors.SurfaceCard
                },
                border = BorderStroke(
                    1.dp,
                    if (uiState.driveConnected) {
                        LifeOsColors.Emerald.copy(alpha = 0.38f)
                    } else {
                        LifeOsColors.HairlineBorder
                    }
                )
            ) {
                Text(
                    text = if (uiState.driveConnected) "Connected" else "Offline",
                    color = if (uiState.driveConnected) LifeOsColors.Emerald else LifeOsColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!uiState.statusMessage.isNullOrBlank()) {
                item(key = "status_banner") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = LifeOsColors.Cyan.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, LifeOsColors.Cyan.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = uiState.statusMessage,
                                color = LifeOsColors.TextPrimary,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissStatusMessage,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = LifeOsColors.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Unified Sync & Account Card
            item(key = "card_sync_account") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (uiState.driveConnected) {
                                    LifeOsColors.Cyan.copy(alpha = 0.14f)
                                } else {
                                    Color(0xFF141822)
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (uiState.driveConnected) {
                                            Icons.Rounded.CloudDone
                                        } else {
                                            Icons.Rounded.CloudOff
                                        },
                                        contentDescription = null,
                                        tint = if (uiState.driveConnected) {
                                            LifeOsColors.Cyan
                                        } else {
                                            LifeOsColors.TextSecondary
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = uiState.selectedAccountName ?: "Google Drive (LifeLog)",
                                    color = LifeOsColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Last sync: ${uiState.lastSyncFormatted}",
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    color = LifeOsColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        if (uiState.driveConnected) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${uiState.pendingUploadsCount} pending",
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    color = LifeOsColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = "${formatGigabytes(uiState.usedBytes)} / ${formatGigabytes(uiState.limitBytes)}",
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    color = LifeOsColors.Cyan,
                                    fontSize = 12.sp
                                )
                            }
                            LinearProgressIndicator(
                                progress = { uiState.storageUsageFraction },
                                color = LifeOsColors.Cyan,
                                trackColor = LifeOsColors.TrackSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape)
                            )
                        }

                        if (!uiState.lastError.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = LifeOsColors.Coral.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, LifeOsColors.Coral.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = uiState.lastError,
                                    color = LifeOsColors.Coral,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }

                        if (uiState.isBusy) {
                            LinearProgressIndicator(
                                color = LifeOsColors.Cyan,
                                trackColor = LifeOsColors.TrackSurface,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (uiState.driveConnected) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onSyncNow,
                                    enabled = !uiState.isBusy,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = LifeOsColors.Cyan,
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudSync,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Sync Now", fontWeight = FontWeight.SemiBold)
                                }

                                OutlinedButton(
                                    onClick = { showDisconnectDialog = true },
                                    enabled = !uiState.isBusy,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder)
                                ) {
                                    Text("Disconnect", color = LifeOsColors.TextSecondary)
                                }
                            }
                        } else {
                            Button(
                                onClick = onConnectDrive,
                                enabled = !uiState.isBusy,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LifeOsColors.Cyan,
                                    contentColor = Color.Black
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Connect Google Drive", fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = {
                                    val pickerIntent = AccountManager.newChooseAccountIntent(
                                        null, null, arrayOf("com.google"),
                                        null, null, null, null
                                    )
                                    accountPickerLauncher.launch(pickerIntent)
                                },
                                enabled = !uiState.isBusy,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Choose Account", color = LifeOsColors.TextPrimary)
                            }
                        }
                    }
                }
            }

            // Compact Restore Card
            item(key = "card_restore") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = LifeOsColors.SurfaceCard,
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDownload,
                                contentDescription = null,
                                tint = LifeOsColors.Cyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Restore from Drive",
                                    color = LifeOsColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Recover entries, sleep & media from LifeLog",
                                    color = LifeOsColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        if (uiState.lastRestoreSummary != null) {
                            Text(
                                text = "Restored ${uiState.lastRestoreSummary.daysRestored}d • " +
                                    "${uiState.lastRestoreSummary.tasksRestored} tasks • " +
                                    "${uiState.lastRestoreSummary.journalEntriesRestored} entries",
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                color = LifeOsColors.Emerald,
                                fontSize = 12.sp
                            )
                        }

                        OutlinedButton(
                            onClick = { showRestoreDialog = true },
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Restore Backup", color = LifeOsColors.TextPrimary)
                        }
                    }
                }
            }
        }
    }

    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            containerColor = LifeOsColors.SurfaceCard,
            title = { Text("Restore from Drive?", color = LifeOsColors.TextPrimary) },
            text = {
                Text(
                    "Downloads missing LifeLog records locally without erasing existing data.",
                    color = LifeOsColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestoreDialog = false
                        onRestoreFromDrive()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LifeOsColors.Cyan,
                        contentColor = Color.Black
                    )
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDialog = false }) {
                    Text("Cancel", color = LifeOsColors.TextSecondary)
                }
            }
        )
    }

    if (showDisconnectDialog) {
        AlertDialog(
            onDismissRequest = { showDisconnectDialog = false },
            containerColor = LifeOsColors.SurfaceCard,
            title = { Text("Disconnect Drive?", color = LifeOsColors.TextPrimary) },
            text = {
                Text(
                    "Stops automatic backups. Local data and existing Drive files stay intact.",
                    color = LifeOsColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectDialog = false
                        onDisconnectDrive()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LifeOsColors.Coral,
                        contentColor = Color.Black
                    )
                ) {
                    Text("Disconnect")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectDialog = false }) {
                    Text("Cancel", color = LifeOsColors.TextSecondary)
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
            containerColor = LifeOsColors.SurfaceCard,
            title = { Text("Decrypt Backup", color = LifeOsColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = uiState.unlockFingerprintPrefix?.let { "Key: $it" }
                            ?: "Enter recovery key to decrypt.",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = LifeOsColors.TextSecondary
                    )

                    if (uiState.hasPassphraseUnlockOption) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !effectiveUsePassphrase,
                                onClick = {
                                    usePassphraseUnlock = false
                                    unlockSecret = ""
                                },
                                label = { Text("24 Words") }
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
                            Text(if (effectiveUsePassphrase) "Passphrase" else "24-word phrase")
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
                    enabled = unlockSecret.isNotBlank() && !uiState.isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LifeOsColors.Cyan,
                        contentColor = Color.Black
                    )
                ) {
                    Text("Unlock")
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
                    Text("Cancel", color = LifeOsColors.TextSecondary)
                }
            }
        )
    }
}

private fun formatGigabytes(bytes: Long): String {
    val gb = bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0 * 1024.0)
    return String.format(Locale.US, "%.2f GB", gb)
}
