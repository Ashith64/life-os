package app.lifeos.ui.sync

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.R
import app.lifeos.core.db.dao.SyncDao
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.security.Bip39Mnemonic
import app.lifeos.security.DelegatingStorageCipher
import app.lifeos.security.EncryptionMeta
import app.lifeos.security.KeyEnvelopeCrypto
import app.lifeos.security.KeystoreMasterKeyStore
import app.lifeos.security.WrappedDekKeyset
import app.lifeos.security.WrappedMasterKeyPassphrase
import app.lifeos.sync.DriveAuthManager
import app.lifeos.sync.DriveAuthState
import app.lifeos.sync.DriveHttpException
import app.lifeos.sync.DriveResolutionRequiredException
import app.lifeos.sync.DriveRestoreCoordinator
import app.lifeos.sync.DriveRestoreSummary
import app.lifeos.sync.DriveSyncCoordinator
import app.lifeos.sync.DriveSyncScheduler
import app.lifeos.sync.EncryptionKeyRequiredException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

data class DriveBackupUiState(
    val driveConnected: Boolean = false,
    val selectedAccountName: String? = null,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val lastSyncFormatted: String = "Never",
    val lastError: String? = null,
    val pendingUploadsCount: Int = 0,
    val pendingDeletesCount: Int = 0,
    val usedBytes: Long = 0L,
    val limitBytes: Long = DEFAULT_DRIVE_LIMIT_BYTES,
    val pendingConsentIntent: PendingIntent? = null,
    val pendingDirectConsentIntent: Intent? = null,
    val lastRestoreSummary: DriveRestoreSummary? = null,
    val needsEncryptionUnlock: Boolean = false,
    val hasPassphraseUnlockOption: Boolean = false,
    val unlockFingerprintPrefix: String? = null
) {
    val storageUsageFraction: Float
        get() = if (limitBytes > 0L) {
            (usedBytes.toDouble() / limitBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }

    companion object {
        const val DEFAULT_DRIVE_LIMIT_BYTES: Long = 15L * 1024L * 1024L * 1024L
    }
}

@HiltViewModel
class DriveBackupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authManager: DriveAuthManager,
    private val syncScheduler: DriveSyncScheduler,
    private val syncCoordinator: DriveSyncCoordinator,
    private val restoreCoordinator: DriveRestoreCoordinator,
    private val syncDao: SyncDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val keystoreMasterKeyStore: KeystoreMasterKeyStore,
    private val delegatingStorageCipher: DelegatingStorageCipher
) : ViewModel() {

    private val json: Json = EventEnvelope.DefaultJson

    private enum class PendingDriveAction {
        SYNC,
        RESTORE
    }

    private data class SyncDaoSnapshot(
        val pendingUploads: Int,
        val pendingDeletes: Int,
        val lastSuccessTs: Long?,
        val lastError: String?
    )

    private data class LocalWorkState(
        val selectedAccountName: String? = null,
        val isBusy: Boolean = false,
        val statusMessage: String? = null,
        val pendingConsentIntent: PendingIntent? = null,
        val pendingDirectConsentIntent: Intent? = null,
        val lastRestoreSummary: DriveRestoreSummary? = null,
        val needsEncryptionUnlock: Boolean = false,
        val hasPassphraseUnlockOption: Boolean = false,
        val unlockFingerprintPrefix: String? = null
    )

    private val localWorkState = MutableStateFlow(
        LocalWorkState(selectedAccountName = authManager.getSelectedAccount()?.name)
    )
    private var pendingAction: PendingDriveAction = PendingDriveAction.SYNC

    private val syncDaoSnapshot = combine(
        syncDao.observePendingUploadCount(),
        syncDao.observePendingDeleteCount(),
        syncDao.observeLastSuccessTs(),
        syncDao.observeLastError()
    ) { uploads, deletes, lastSuccess, lastError ->
        SyncDaoSnapshot(
            pendingUploads = uploads,
            pendingDeletes = deletes,
            lastSuccessTs = lastSuccess,
            lastError = lastError
        )
    }

    val uiState: StateFlow<DriveBackupUiState> = combine(
        preferencesRepository.preferences,
        syncDaoSnapshot,
        localWorkState
    ) { prefs, dao, work ->
        val effectiveLastSyncTs = listOfNotNull(prefs.lastDriveSyncTs, dao.lastSuccessTs).maxOrNull()
        val effectiveError = prefs.lastDriveSyncError ?: dao.lastError
        val effectiveLimit = prefs.driveLimitBytes
            ?.takeIf { it > 0L }
            ?: DriveBackupUiState.DEFAULT_DRIVE_LIMIT_BYTES

        DriveBackupUiState(
            driveConnected = prefs.driveConnected,
            selectedAccountName = work.selectedAccountName,
            isBusy = work.isBusy,
            statusMessage = work.statusMessage,
            lastSyncFormatted = formatTimestamp(effectiveLastSyncTs),
            lastError = effectiveError,
            pendingUploadsCount = dao.pendingUploads,
            pendingDeletesCount = dao.pendingDeletes,
            usedBytes = prefs.driveUsedBytes ?: 0L,
            limitBytes = effectiveLimit,
            pendingConsentIntent = work.pendingConsentIntent,
            pendingDirectConsentIntent = work.pendingDirectConsentIntent,
            lastRestoreSummary = work.lastRestoreSummary,
            needsEncryptionUnlock = work.needsEncryptionUnlock,
            hasPassphraseUnlockOption = work.hasPassphraseUnlockOption,
            unlockFingerprintPrefix = work.unlockFingerprintPrefix
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DriveBackupUiState()
    )

    fun selectGoogleAccount(account: Account?) {
        authManager.setSelectedAccount(account)
        localWorkState.update { it.copy(selectedAccountName = account?.name) }
    }

    fun connectWithAccount(account: Account) {
        if (localWorkState.value.isBusy) return
        pendingAction = PendingDriveAction.SYNC
        authManager.setSelectedAccount(account)

        viewModelScope.launch {
            localWorkState.update {
                it.copy(
                    selectedAccountName = account.name,
                    isBusy = true,
                    statusMessage = "Authorizing Google Drive…"
                )
            }
            when (val authState = authManager.authorizeWithAccount(account)) {
                is DriveAuthState.Authorized -> onAuthorizedConnected()
                is DriveAuthState.ResolutionRequired -> {
                    val direct = authState.directIntent
                    localWorkState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = null,
                            pendingConsentIntent = if (direct == null) authState.pendingIntent else null,
                            pendingDirectConsentIntent = direct
                        )
                    }
                }
                is DriveAuthState.Error -> {
                    preferencesRepository.recordDriveSyncError(authState.message)
                    localWorkState.update {
                        it.copy(isBusy = false, statusMessage = authState.message)
                    }
                }
            }
        }
    }

    fun connectDrive() {
        if (localWorkState.value.isBusy) return
        pendingAction = PendingDriveAction.SYNC

        viewModelScope.launch {
            localWorkState.update {
                it.copy(isBusy = true, statusMessage = "Connecting to Google Drive…")
            }
            when (val authState = authManager.authorize()) {
                is DriveAuthState.Authorized -> {
                    onAuthorizedConnected()
                }

                is DriveAuthState.ResolutionRequired -> {
                    localWorkState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = null,
                            pendingConsentIntent = authState.pendingIntent
                        )
                    }
                }

                is DriveAuthState.Error -> {
                    preferencesRepository.recordDriveSyncError(authState.message)
                    localWorkState.update {
                        it.copy(isBusy = false, statusMessage = authState.message)
                    }
                }
            }
        }
    }

    fun onConsentResult(resultCode: Int, data: Intent?) {
        viewModelScope.launch {
            when (val result = authManager.parseConsentResult(resultCode, data)) {
                is DriveAuthState.Authorized -> {
                    onAuthorizedConnected()
                }

                is DriveAuthState.ResolutionRequired -> {
                    localWorkState.update {
                        it.copy(
                            isBusy = false,
                            pendingConsentIntent = result.pendingIntent
                        )
                    }
                }

                is DriveAuthState.Error -> {
                    preferencesRepository.recordDriveSyncError(result.message)
                    localWorkState.update {
                        it.copy(isBusy = false, statusMessage = result.message)
                    }
                }
            }
        }
    }

    fun consumeConsentIntent() {
        localWorkState.update {
            it.copy(
                pendingConsentIntent = null,
                pendingDirectConsentIntent = null
            )
        }
    }

    fun disconnectDrive() {
        if (localWorkState.value.isBusy) return

        viewModelScope.launch {
            localWorkState.update {
                it.copy(isBusy = true, statusMessage = "Disconnecting Google Drive…")
            }
            try {
                syncScheduler.cancelAllSyncWork()
                authManager.disconnect()
                localWorkState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "Disconnected from Google Drive.",
                        lastRestoreSummary = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                localWorkState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "Disconnected locally from Google Drive."
                    )
                }
            }
        }
    }

    fun syncNow() {
        if (localWorkState.value.isBusy) return
        pendingAction = PendingDriveAction.SYNC

        viewModelScope.launch {
            executeSyncInternal()
        }
    }

    fun restoreFromDrive() {
        if (localWorkState.value.isBusy) return
        pendingAction = PendingDriveAction.RESTORE

        viewModelScope.launch {
            executeRestoreInternal()
        }
    }

    fun clearStatusMessage() {
        localWorkState.update { it.copy(statusMessage = null) }
    }

    fun dismissEncryptionUnlockDialog() {
        localWorkState.update {
            it.copy(
                needsEncryptionUnlock = false,
                hasPassphraseUnlockOption = false,
                unlockFingerprintPrefix = null
            )
        }
    }

    fun unlockAndResumeDriveRestore(secret: String, usePassphrase: Boolean) {
        if (localWorkState.value.isBusy) return
        val expectedFingerprint = localWorkState.value.unlockFingerprintPrefix

        viewModelScope.launch {
            localWorkState.update {
                it.copy(isBusy = true, statusMessage = "Unlocking encryption key…")
            }

            val unlockResult = withContext(Dispatchers.IO) {
                var masterKey: ByteArray? = null
                var keysetBytes: ByteArray? = null
                try {
                    val metaDir = File(
                        File(context.filesDir, DayMirrorRegenerator.ROOT_DIR_NAME),
                        EncryptionMeta.META_DIR_NAME
                    )
                    val dekFile = File(metaDir, EncryptionMeta.FILE_DEK_KEYSET)
                    if (!dekFile.exists()) {
                        return@withContext Result.failure<Unit>(
                            IllegalStateException("Missing dek_keyset.enc in backup.")
                        )
                    }

                    masterKey = if (usePassphrase) {
                        val passFile = File(metaDir, EncryptionMeta.FILE_MK_PASSPHRASE)
                        if (!passFile.exists()) {
                            return@withContext Result.failure<Unit>(
                                IllegalStateException("Passphrase envelope not found.")
                            )
                        }
                        val wrappedMk = json.decodeFromString<WrappedMasterKeyPassphrase>(
                            passFile.readText(StandardCharsets.UTF_8)
                        )
                        KeyEnvelopeCrypto.unwrapMasterKeyWithPassphrase(secret, wrappedMk)
                    } else {
                        val wordlist = context.resources.openRawResource(R.raw.bip39_english).use {
                            Bip39Mnemonic.loadWordlist(it)
                        }
                        val words = Bip39Mnemonic.parsePhrase(secret)
                        Bip39Mnemonic.mnemonicToEntropy(words, wordlist)
                    }

                    if (!expectedFingerprint.isNullOrBlank()) {
                        val actualFingerprint = KeyEnvelopeCrypto.masterKeyFingerprintPrefix(masterKey)
                        if (!actualFingerprint.equals(expectedFingerprint, ignoreCase = true)) {
                            return@withContext Result.failure<Unit>(
                                IllegalArgumentException("Recovery key does not match backup fingerprint.")
                            )
                        }
                    }

                    val wrappedDek = json.decodeFromString<WrappedDekKeyset>(
                        dekFile.readText(StandardCharsets.UTF_8)
                    )
                    keysetBytes = KeyEnvelopeCrypto.unwrapDekKeyset(masterKey, wrappedDek)

                    keystoreMasterKeyStore.saveMasterKey(masterKey)
                    delegatingStorageCipher.activateWithKeyset(keysetBytes)
                    Result.success(Unit)
                } catch (e: Exception) {
                    Result.failure(e)
                } finally {
                    masterKey?.fill(0)
                    keysetBytes?.fill(0)
                }
            }

            unlockResult.fold(
                onSuccess = {
                    localWorkState.update {
                        it.copy(
                            needsEncryptionUnlock = false,
                            hasPassphraseUnlockOption = false,
                            unlockFingerprintPrefix = null
                        )
                    }
                    executeRestoreInternal()
                },
                onFailure = { err ->
                    localWorkState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = err.message ?: "Invalid recovery secret."
                        )
                    }
                }
            )
        }
    }

    private suspend fun onAuthorizedConnected() {
        preferencesRepository.setDriveConnected(true)
        preferencesRepository.recordDriveSyncError(null)
        syncScheduler.schedulePeriodicSync()

        when (pendingAction) {
            PendingDriveAction.SYNC -> executeSyncInternal()
            PendingDriveAction.RESTORE -> executeRestoreInternal()
        }
    }

    private suspend fun executeSyncInternal() {
        localWorkState.update {
            it.copy(isBusy = true, statusMessage = "Backing up LifeLog to Google Drive…")
        }
        try {
            val summary = syncCoordinator.syncNow()
            val message = if (summary.isSuccess) {
                if (summary.uploadedCount == 0 && summary.deletedCount == 0) {
                    "Already up to date (${summary.skippedCount} files verified)."
                } else {
                    "Backup complete: ${summary.uploadedCount} uploaded, " +
                        "${summary.deletedCount} deleted, ${summary.skippedCount} unchanged."
                }
            } else {
                "Backup finished with ${summary.failedCount} error(s)."
            }
            localWorkState.update {
                it.copy(isBusy = false, statusMessage = message)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: EncryptionKeyRequiredException) {
            pendingAction = PendingDriveAction.RESTORE
            localWorkState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = "Enter your recovery key to decrypt the restored backup.",
                    needsEncryptionUnlock = true,
                    hasPassphraseUnlockOption = e.hasPassphraseEnvelope,
                    unlockFingerprintPrefix = e.mkFingerprintPrefix
                )
            }
        } catch (e: DriveResolutionRequiredException) {
            pendingAction = PendingDriveAction.SYNC
            localWorkState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = "Google Drive consent is required to continue.",
                    pendingConsentIntent = e.pendingIntent
                )
            }
        } catch (e: DriveHttpException) {
            val msg = "Drive backup failed (HTTP ${e.statusCode})."
            preferencesRepository.recordDriveSyncError(msg)
            localWorkState.update {
                it.copy(isBusy = false, statusMessage = msg)
            }
        } catch (_: Exception) {
            val msg = "Drive backup failed. Check your connection and try again."
            preferencesRepository.recordDriveSyncError(msg)
            localWorkState.update {
                it.copy(isBusy = false, statusMessage = msg)
            }
        }
    }

    private suspend fun executeRestoreInternal() {
        localWorkState.update {
            it.copy(isBusy = true, statusMessage = "Restoring LifeLog from Google Drive…")
        }
        try {
            val summary = restoreCoordinator.restoreFromDrive()
            preferencesRepository.setDriveConnected(true)
            syncScheduler.schedulePeriodicSync()

            val message = if (summary.filesDownloaded == 0) {
                "No backup files were found in LifeLog on Google Drive."
            } else {
                "Restored ${summary.daysRestored} day(s) (${summary.filesDownloaded} files)."
            }
            localWorkState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = message,
                    lastRestoreSummary = summary
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: EncryptionKeyRequiredException) {
            pendingAction = PendingDriveAction.RESTORE
            localWorkState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = "Enter your recovery key to decrypt the restored backup.",
                    needsEncryptionUnlock = true,
                    hasPassphraseUnlockOption = e.hasPassphraseEnvelope,
                    unlockFingerprintPrefix = e.mkFingerprintPrefix
                )
            }
        } catch (e: DriveResolutionRequiredException) {
            pendingAction = PendingDriveAction.RESTORE
            localWorkState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = "Google Drive consent is required to restore.",
                    pendingConsentIntent = e.pendingIntent
                )
            }
        } catch (e: DriveHttpException) {
            val msg = "Drive restore failed (HTTP ${e.statusCode})."
            preferencesRepository.recordDriveSyncError(msg)
            localWorkState.update {
                it.copy(isBusy = false, statusMessage = msg)
            }
        } catch (_: Exception) {
            val msg = "Drive restore failed. Check your connection and try again."
            preferencesRepository.recordDriveSyncError(msg)
            localWorkState.update {
                it.copy(isBusy = false, statusMessage = msg)
            }
        }
    }

    private fun formatTimestamp(epochMs: Long?): String {
        if (epochMs == null || epochMs <= 0L) return "Never"
        return Instant.ofEpochMilli(epochMs)
            .atZone(ZoneId.systemDefault())
            .format(DATE_TIME_FORMATTER)
    }

    private companion object {
        val DATE_TIME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.US)
    }
}
