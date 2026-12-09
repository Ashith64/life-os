package app.lifeos.ui.security

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.lifeos.R
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.model.EventEnvelope
import app.lifeos.security.Bip39Mnemonic
import app.lifeos.security.DelegatingStorageCipher
import app.lifeos.security.EncryptionMeta
import app.lifeos.security.EncryptionMigrationWorker
import app.lifeos.security.KeyEnvelopeCrypto
import app.lifeos.security.KeystoreMasterKeyStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import javax.inject.Inject

enum class EncryptionWizardStep {
    IDLE,
    SHOW_PHRASE,
    CONFIRM_WORDS
}

data class EncryptionUiState(
    val migrationState: String = EncryptionMeta.STATE_UNENCRYPTED,
    val mkFingerprintPrefix: String? = null,
    val hasPassphraseWrapper: Boolean = false,
    val wizardStep: EncryptionWizardStep = EncryptionWizardStep.IDLE,
    val generatedWords: List<String> = emptyList(),
    val challengeIndices: List<Int> = emptyList(),
    val isBusy: Boolean = false,
    val progressCompleted: Int = 0,
    val progressTotal: Int = 0,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class EncryptionViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val keystoreMasterKeyStore: KeystoreMasterKeyStore,
    private val delegatingStorageCipher: DelegatingStorageCipher
) : ViewModel() {

    private val json: Json = EventEnvelope.DefaultJson
    private val secureRandom = SecureRandom()

    private val _uiState = MutableStateFlow(EncryptionUiState())
    val uiState: StateFlow<EncryptionUiState> = _uiState.asStateFlow()

    private var pendingMasterKey: ByteArray? = null

    init {
        refreshStatus()
        observeMigrationWork()
    }

    fun refreshStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            val metaDir = metaDir()
            val metaFile = File(metaDir, EncryptionMeta.FILE_ENCRYPTION_META)
            val passphraseFile = File(metaDir, EncryptionMeta.FILE_MK_PASSPHRASE)

            val meta = if (metaFile.exists()) {
                runCatching {
                    json.decodeFromString<EncryptionMeta>(
                        metaFile.readText(StandardCharsets.UTF_8)
                    )
                }.getOrNull()
            } else {
                null
            }

            val state = meta?.migrationState ?: EncryptionMeta.STATE_UNENCRYPTED
            val hasPassphrase = passphraseFile.exists() && passphraseFile.length() > 0L

            _uiState.update { current ->
                current.copy(
                    migrationState = state,
                    mkFingerprintPrefix = meta?.mkFingerprintSha256Prefix,
                    hasPassphraseWrapper = hasPassphrase
                )
            }
        }
    }

    fun beginSetupWizard() {
        if (_uiState.value.isBusy) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val wordlist = context.resources.openRawResource(R.raw.bip39_english).use {
                    Bip39Mnemonic.loadWordlist(it)
                }
                val masterKey = KeyEnvelopeCrypto.generateMasterKey()
                val words = Bip39Mnemonic.entropyToMnemonic(masterKey, wordlist)
                val challengeIndices = pickThreeSortedIndices()

                clearPendingMasterKey()
                pendingMasterKey = masterKey

                _uiState.update {
                    it.copy(
                        wizardStep = EncryptionWizardStep.SHOW_PHRASE,
                        generatedWords = words,
                        challengeIndices = challengeIndices,
                        statusMessage = null,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        errorMessage = e.message ?: "Unable to generate recovery phrase."
                    )
                }
            }
        }
    }

    fun proceedToWordConfirmation() {
        if (_uiState.value.wizardStep != EncryptionWizardStep.SHOW_PHRASE) return
        _uiState.update {
            it.copy(
                wizardStep = EncryptionWizardStep.CONFIRM_WORDS,
                errorMessage = null
            )
        }
    }

    fun cancelSetupWizard() {
        clearPendingMasterKey()
        _uiState.update {
            it.copy(
                wizardStep = EncryptionWizardStep.IDLE,
                generatedWords = emptyList(),
                challengeIndices = emptyList(),
                errorMessage = null
            )
        }
    }

    fun confirmAndStartMigration(
        wordInputs: Map<Int, String>,
        optionalPassphrase: String
    ) {
        val state = _uiState.value
        if (state.isBusy) return

        val mk = pendingMasterKey
        if (
            mk == null ||
            state.generatedWords.size != Bip39Mnemonic.WORD_COUNT ||
            state.challengeIndices.size != 3
        ) {
            _uiState.update { it.copy(errorMessage = "Recovery session expired. Please start again.") }
            cancelSetupWizard()
            return
        }

        for (wordIndex in state.challengeIndices) {
            val expected = state.generatedWords[wordIndex].trim().lowercase(Locale.US)
            val actual = wordInputs[wordIndex].orEmpty().trim().lowercase(Locale.US)
            if (actual != expected) {
                _uiState.update {
                    it.copy(
                        errorMessage = "Word #${wordIndex + 1} does not match. Check your written phrase."
                    )
                }
                return
            }
        }

        val trimmedPassphrase = optionalPassphrase.takeIf { it.isNotEmpty() }
        if (trimmedPassphrase != null && trimmedPassphrase.length < MIN_PASSPHRASE_LENGTH) {
            _uiState.update {
                it.copy(
                    errorMessage = "Passphrase must be at least $MIN_PASSPHRASE_LENGTH characters or left blank."
                )
            }
            return
        }

        val mkB64 = Base64.getEncoder().encodeToString(mk)
        clearPendingMasterKey()

        _uiState.update {
            it.copy(
                wizardStep = EncryptionWizardStep.IDLE,
                generatedWords = emptyList(),
                challengeIndices = emptyList(),
                isBusy = true,
                statusMessage = "Starting encryption migration…",
                errorMessage = null
            )
        }

        enqueueMigrationWork(
            mode = EncryptionMigrationWorker.MODE_MIGRATE,
            masterKeyB64 = mkB64,
            passphrase = trimmedPassphrase
        )
    }

    fun resumePendingMigration() {
        if (_uiState.value.isBusy) return
        _uiState.update {
            it.copy(
                isBusy = true,
                statusMessage = "Resuming encryption migration…",
                errorMessage = null
            )
        }
        enqueueMigrationWork(
            mode = EncryptionMigrationWorker.MODE_MIGRATE,
            masterKeyB64 = null,
            passphrase = null
        )
    }

    fun startRollback() {
        if (_uiState.value.isBusy) return
        clearPendingMasterKey()
        _uiState.update {
            it.copy(
                wizardStep = EncryptionWizardStep.IDLE,
                generatedWords = emptyList(),
                challengeIndices = emptyList(),
                isBusy = true,
                statusMessage = "Rolling back to plaintext…",
                errorMessage = null
            )
        }
        enqueueMigrationWork(
            mode = EncryptionMigrationWorker.MODE_ROLLBACK,
            masterKeyB64 = null,
            passphrase = null
        )
    }

    fun setOrUpdatePassphrase(passphrase: String) {
        if (_uiState.value.isBusy) return
        if (passphrase.length < MIN_PASSPHRASE_LENGTH) {
            _uiState.update {
                it.copy(
                    errorMessage = "Passphrase must be at least $MIN_PASSPHRASE_LENGTH characters."
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(isBusy = true, statusMessage = null, errorMessage = null)
            }

            val result = withContext(Dispatchers.IO) {
                val masterKey = keystoreMasterKeyStore.loadMasterKey()
                    ?: return@withContext Result.failure<Unit>(
                        IllegalStateException("Master key is not available in Keystore.")
                    )
                try {
                    val wrapped = KeyEnvelopeCrypto.wrapMasterKeyWithPassphrase(
                        masterKey = masterKey,
                        passphrase = passphrase
                    )
                    val metaDir = metaDir()
                    if (!metaDir.exists()) metaDir.mkdirs()
                    val passphraseFile = File(metaDir, EncryptionMeta.FILE_MK_PASSPHRASE)
                    writeTextAtomically(passphraseFile, json.encodeToString(wrapped))
                    Result.success(Unit)
                } catch (e: Exception) {
                    Result.failure(e)
                } finally {
                    masterKey.fill(0)
                }
            }

            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            hasPassphraseWrapper = true,
                            statusMessage = "Recovery passphrase saved."
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = err.message ?: "Failed to update recovery passphrase."
                        )
                    }
                }
            )
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    override fun onCleared() {
        clearPendingMasterKey()
        super.onCleared()
    }

    private fun observeMigrationWork() {
        viewModelScope.launch {
            WorkManager.getInstance(context)
                .getWorkInfosForUniqueWorkFlow(EncryptionMigrationWorker.UNIQUE_WORK_NAME)
                .collect { infos ->
                    val latest = infos.firstOrNull() ?: return@collect
                    val running = latest.state == WorkInfo.State.RUNNING ||
                        latest.state == WorkInfo.State.ENQUEUED

                    val completed = latest.progress.getInt(
                        EncryptionMigrationWorker.KEY_PROGRESS_COMPLETED,
                        latest.outputData.getInt(EncryptionMigrationWorker.KEY_PROGRESS_COMPLETED, 0)
                    )
                    val total = latest.progress.getInt(
                        EncryptionMigrationWorker.KEY_PROGRESS_TOTAL,
                        latest.outputData.getInt(EncryptionMigrationWorker.KEY_PROGRESS_TOTAL, 0)
                    )
                    val error = if (latest.state == WorkInfo.State.FAILED) {
                        latest.outputData.getString(EncryptionMigrationWorker.KEY_ERROR)
                            ?: "Encryption task failed."
                    } else {
                        null
                    }

                    _uiState.update { current ->
                        current.copy(
                            isBusy = running,
                            progressCompleted = completed,
                            progressTotal = total,
                            errorMessage = error ?: current.errorMessage,
                            statusMessage = when (latest.state) {
                                WorkInfo.State.SUCCEEDED -> "Encryption state updated."
                                WorkInfo.State.CANCELLED -> "Migration cancelled."
                                else -> current.statusMessage
                            }
                        )
                    }

                    if (!running) {
                        delegatingStorageCipher.reloadFromStorage()
                        refreshStatus()
                    }
                }
        }
    }

    private fun enqueueMigrationWork(
        mode: String,
        masterKeyB64: String?,
        passphrase: String?
    ) {
        val data = workDataOf(
            EncryptionMigrationWorker.KEY_MODE to mode,
            EncryptionMigrationWorker.KEY_MASTER_KEY_B64 to masterKeyB64,
            EncryptionMigrationWorker.KEY_PASSPHRASE to passphrase
        )
        val request = OneTimeWorkRequestBuilder<EncryptionMigrationWorker>()
            .setInputData(data)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            EncryptionMigrationWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    private fun pickThreeSortedIndices(): List<Int> {
        val chosen = linkedSetOf<Int>()
        while (chosen.size < 3) {
            chosen.add(secureRandom.nextInt(Bip39Mnemonic.WORD_COUNT))
        }
        return chosen.sorted()
    }

    private fun clearPendingMasterKey() {
        pendingMasterKey?.fill(0)
        pendingMasterKey = null
    }

    private fun metaDir(): File = File(
        File(context.filesDir, DayMirrorRegenerator.ROOT_DIR_NAME),
        EncryptionMeta.META_DIR_NAME
    )

    private fun writeTextAtomically(targetFile: File, content: String) {
        val parent = targetFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tempFile = File(parent, ".${targetFile.name}.tmp")
        try {
            tempFile.outputStream().use { out ->
                out.write(content.toByteArray(StandardCharsets.UTF_8))
                out.flush()
            }
            try {
                Files.move(
                    tempFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tempFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }
    }

    companion object {
        const val MIN_PASSPHRASE_LENGTH = 8
    }
}
