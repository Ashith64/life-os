package app.lifeos.ui.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.lifeos.security.EncryptionMeta
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.LifeOsGroupedShapes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EncryptionScreen(
    uiState: EncryptionUiState,
    onBeginSetupWizard: () -> Unit,
    onProceedToWordConfirmation: () -> Unit,
    onCancelSetupWizard: () -> Unit,
    onConfirmAndStartMigration: (Map<Int, String>, String) -> Unit,
    onResumePendingMigration: () -> Unit,
    onStartRollback: () -> Unit,
    onSetOrUpdatePassphrase: (String) -> Unit,
    onClearMessages: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showRollbackDialog by rememberSaveable { mutableStateOf(false) }
    var showPassphraseDialog by rememberSaveable { mutableStateOf(false) }
    var passphraseDialogInput by rememberSaveable { mutableStateOf("") }
    var wizardPassphraseInput by rememberSaveable { mutableStateOf("") }
    val wordInputs = remember(uiState.challengeIndices, uiState.wizardStep) {
        mutableStateMapOf<Int, String>().apply {
            uiState.challengeIndices.forEach { idx -> put(idx, "") }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = "Encryption & Recovery",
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
            if (!uiState.errorMessage.isNullOrBlank()) {
                item(key = "encryption_error_banner") {
                    MessageBannerCard(
                        message = uiState.errorMessage,
                        isError = true,
                        onDismiss = onClearMessages
                    )
                }
            }

            if (!uiState.statusMessage.isNullOrBlank()) {
                item(key = "encryption_status_banner") {
                    MessageBannerCard(
                        message = uiState.statusMessage,
                        isError = false,
                        onDismiss = onClearMessages
                    )
                }
            }

            item(key = "section_encryption") {
                Text(
                    text = "ENCRYPTION & RECOVERY",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp, bottom = 8.dp, start = 4.dp)
                )
            }

            item(key = "card_encryption_status") {
                EncryptionStatusCard(uiState = uiState)
            }

            if (uiState.isBusy) {
                item(key = "card_migration_progress") {
                    Surface(
                        shape = LifeOsGroupedShapes.VerticalMiddle,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val progressText = if (uiState.progressTotal > 0) {
                                "Processing files (${uiState.progressCompleted} / ${uiState.progressTotal})…"
                            } else {
                                "Working…"
                            }
                            Text(
                                text = progressText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (uiState.progressTotal > 0) {
                                val fraction = (uiState.progressCompleted.toFloat() / uiState.progressTotal.toFloat())
                                    .coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }

            when (uiState.wizardStep) {
                EncryptionWizardStep.SHOW_PHRASE -> {
                    item(key = "card_show_phrase") {
                        RecoveryPhraseCard(
                            words = uiState.generatedWords,
                            onIHaveWrittenDown = {
                                wizardPassphraseInput = ""
                                onProceedToWordConfirmation()
                            },
                            onCancel = {
                                wizardPassphraseInput = ""
                                onCancelSetupWizard()
                            }
                        )
                    }
                }

                EncryptionWizardStep.CONFIRM_WORDS -> {
                    item(key = "card_confirm_words") {
                        ConfirmWordsCard(
                            challengeIndices = uiState.challengeIndices,
                            wordInputs = wordInputs,
                            passphrase = wizardPassphraseInput,
                            isBusy = uiState.isBusy,
                            onPassphraseChanged = { wizardPassphraseInput = it },
                            onBack = {
                                wizardPassphraseInput = ""
                                onCancelSetupWizard()
                            },
                            onStartMigration = {
                                val snapshotInputs = wordInputs.toMap()
                                val pass = wizardPassphraseInput
                                wizardPassphraseInput = ""
                                onConfirmAndStartMigration(snapshotInputs, pass)
                            }
                        )
                    }
                }

                EncryptionWizardStep.IDLE -> {
                    when (uiState.migrationState) {
                        EncryptionMeta.STATE_MIGRATING -> {
                            item(key = "card_migrating_actions") {
                                Surface(
                                    shape = LifeOsGroupedShapes.VerticalBottom,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Incomplete Migration",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Resume encrypting remaining files safely without double-encrypting, or cancel and roll back to plaintext.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Button(
                                            onClick = onResumePendingMigration,
                                            enabled = !uiState.isBusy,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Resume Migration")
                                        }
                                        OutlinedButton(
                                            onClick = { showRollbackDialog = true },
                                            enabled = !uiState.isBusy,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Cancel & Rollback")
                                        }
                                    }
                                }
                            }
                        }

                        EncryptionMeta.STATE_ENCRYPTED -> {
                            item(key = "card_encrypted_actions") {
                                Surface(
                                    shape = LifeOsGroupedShapes.VerticalBottom,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Key Management",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Your master key is stored locally in Android Keystore and can also be recovered using your 24-word BIP-39 phrase or an scrypt recovery passphrase.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Button(
                                            onClick = {
                                                passphraseDialogInput = ""
                                                showPassphraseDialog = true
                                            },
                                            enabled = !uiState.isBusy,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Key,
                                                contentDescription = null,
                                                modifier = Modifier.padding(end = 8.dp)
                                            )
                                            Text("Add / Update Recovery Passphrase")
                                        }
                                        OutlinedButton(
                                            onClick = { showRollbackDialog = true },
                                            enabled = !uiState.isBusy,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Disable Encryption (Rollback)")
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            item(key = "card_setup_encryption") {
                                Surface(
                                    shape = LifeOsGroupedShapes.VerticalBottom,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Encrypt Local LifeLog & Backups",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Generates a 256-bit master key and 24-word BIP-39 recovery phrase, wraps a Tink StreamingAead (AES-256-GCM) keyset in LifeLog/_meta/, and encrypts your day files.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Button(
                                            onClick = onBeginSetupWizard,
                                            enabled = !uiState.isBusy,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Set Up Encryption")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPassphraseDialog) {
        AlertDialog(
            onDismissRequest = { showPassphraseDialog = false },
            title = { Text("Recovery Passphrase") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter a passphrase (at least ${EncryptionViewModel.MIN_PASSPHRASE_LENGTH} characters) to wrap your master key with scrypt in LifeLog/_meta/mk_passphrase.enc.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = passphraseDialogInput,
                        onValueChange = { passphraseDialogInput = it },
                        label = { Text("Passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val value = passphraseDialogInput
                        passphraseDialogInput = ""
                        showPassphraseDialog = false
                        onSetOrUpdatePassphrase(value)
                    },
                    enabled = passphraseDialogInput.length >= EncryptionViewModel.MIN_PASSPHRASE_LENGTH
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        passphraseDialogInput = ""
                        showPassphraseDialog = false
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showRollbackDialog) {
        AlertDialog(
            onDismissRequest = { showRollbackDialog = false },
            title = { Text("Disable encryption & roll back?") },
            text = {
                Text(
                    "Encrypted LifeLog day files will be decrypted back to plaintext and " +
                        "local Keystore & _meta encryption files will be removed."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRollbackDialog = false
                        onStartRollback()
                    }
                ) {
                    Text("Rollback")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRollbackDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun EncryptionStatusCard(uiState: EncryptionUiState) {
    val isEncrypted = uiState.migrationState == EncryptionMeta.STATE_ENCRYPTED
    val containerColor = if (isEncrypted) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val primaryTextColor = if (isEncrypted) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondaryTextColor = if (isEncrypted) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val statusTitle = when (uiState.migrationState) {
        EncryptionMeta.STATE_ENCRYPTED -> "Encrypted (Tink StreamingAead)"
        EncryptionMeta.STATE_MIGRATING -> "Migration In Progress"
        else -> "Unencrypted"
    }

    Surface(
        shape = LifeOsGroupedShapes.VerticalTop,
        color = containerColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (isEncrypted) Icons.Rounded.EnhancedEncryption else Icons.Rounded.LockOpen,
                contentDescription = null,
                tint = primaryTextColor
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = statusTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = primaryTextColor
                )
                if (!uiState.mkFingerprintPrefix.isNullOrBlank()) {
                    Text(
                        text = "Master key fingerprint: ${uiState.mkFingerprintPrefix}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = secondaryTextColor
                    )
                }
                Text(
                    text = if (uiState.hasPassphraseWrapper) {
                        "Passphrase recovery: Configured"
                    } else {
                        "Passphrase recovery: Not configured"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = secondaryTextColor
                )
            }
        }
    }
}

@Composable
private fun RecoveryPhraseCard(
    words: List<String>,
    onIHaveWrittenDown: () -> Unit,
    onCancel: () -> Unit
) {
    Surface(
        shape = LifeOsGroupedShapes.VerticalBottom,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "24-Word Recovery Phrase",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Surface(
                shape = LifeOsGroupedShapes.VerticalMiddle,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = "FLAG_SECURE blocks screenshots and screen capture. Write these 24 words down offline — lost keys cannot be recovered by Life OS.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            val half = words.size / 2
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in 0 until half) {
                    val leftIndex = row
                    val rightIndex = row + half
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MnemonicWordSlot(
                            number = leftIndex + 1,
                            word = words.getOrElse(leftIndex) { "" },
                            modifier = Modifier.weight(1f)
                        )
                        MnemonicWordSlot(
                            number = rightIndex + 1,
                            word = words.getOrElse(rightIndex) { "" },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Button(
                onClick = onIHaveWrittenDown,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("I Wrote These Down")
            }
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Cancel")
            }
        }
    }
}

@Composable
private fun MnemonicWordSlot(
    number: Int,
    word: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = LifeOsGroupedShapes.VerticalMiddle,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Text(
            text = "$number. $word",
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun ConfirmWordsCard(
    challengeIndices: List<Int>,
    wordInputs: MutableMap<Int, String>,
    passphrase: String,
    isBusy: Boolean,
    onPassphraseChanged: (String) -> Unit,
    onBack: () -> Unit,
    onStartMigration: () -> Unit
) {
    val allWordsEntered = challengeIndices.isNotEmpty() &&
        challengeIndices.all { idx -> !wordInputs[idx].isNullOrBlank() }

    Surface(
        shape = LifeOsGroupedShapes.VerticalBottom,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(LifeOsDimens.GlanceCardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Verify Recovery Phrase",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Enter the requested words from your written 24-word phrase, plus an optional recovery passphrase.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            challengeIndices.forEach { idx ->
                OutlinedTextField(
                    value = wordInputs[idx].orEmpty(),
                    onValueChange = { wordInputs[idx] = it },
                    label = { Text("Word #${idx + 1}") },
                    singleLine = true,
                    enabled = !isBusy,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = passphrase,
                onValueChange = onPassphraseChanged,
                label = { Text("Optional recovery passphrase") },
                supportingText = {
                    Text("Optional (${EncryptionViewModel.MIN_PASSPHRASE_LENGTH}+ chars if set)")
                },
                singleLine = true,
                enabled = !isBusy,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = onStartMigration,
                enabled = !isBusy && allWordsEntered,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Encrypt LifeLog")
            }
            OutlinedButton(
                onClick = onBack,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Back")
            }
        }
    }
}

@Composable
private fun MessageBannerCard(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        shape = LifeOsGroupedShapes.SingleItem,
        color = containerColor,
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
                color = contentColor,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss",
                    tint = contentColor
                )
            }
        }
    }
}
