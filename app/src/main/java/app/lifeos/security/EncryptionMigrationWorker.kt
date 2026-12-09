package app.lifeos.security

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.sync.DriveSyncScheduler
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64

/**
 * Background WorkManager worker executing resumable local-to-encrypted migration or rollback.
 *
 * - Stores the migration journal outside `LifeLog/` (`noBackupFilesDir/lifeos_keystore/`) so it is
 *   never uploaded to Drive.
 * - Preserves an existing `_meta/dek_keyset.enc` on migration resume so partially migrated files
 *   are never orphaned under a different DEK.
 */
@HiltWorker
class EncryptionMigrationWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val keystoreMasterKeyStore: KeystoreMasterKeyStore,
    private val delegatingStorageCipher: DelegatingStorageCipher,
    private val preferencesRepository: UserPreferencesRepository,
    private val driveSyncScheduler: DriveSyncScheduler
) : CoroutineWorker(appContext, params) {

    private val json: Json = EventEnvelope.DefaultJson

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val mode = inputData.getString(KEY_MODE) ?: MODE_MIGRATE
        val lifeLogRoot = File(applicationContext.filesDir, DayMirrorRegenerator.ROOT_DIR_NAME)
        val journalFile = File(
            File(applicationContext.noBackupFilesDir, JOURNAL_DIR_NAME),
            JOURNAL_FILE_NAME
        )

        try {
            when (mode) {
                MODE_MIGRATE -> runMigrate(lifeLogRoot, journalFile)
                MODE_ROLLBACK -> runRollback(lifeLogRoot, journalFile)
                else -> Result.failure(
                    workDataOf(KEY_ERROR to "Unknown encryption migration mode: $mode")
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val safeError = e::class.java.simpleName.ifBlank { "MigrationError" }
            Result.failure(workDataOf(KEY_ERROR to safeError))
        }
    }

    private suspend fun runMigrate(
        lifeLogRoot: File,
        journalFile: File
    ): Result {
        val metaDir = File(lifeLogRoot, EncryptionMeta.META_DIR_NAME)
        if (!metaDir.exists()) {
            metaDir.mkdirs()
        }

        val masterKey = resolveMasterKeyForWork()
            ?: return Result.failure(workDataOf(KEY_ERROR to "Master key unavailable"))

        var keysetBytes: ByteArray? = null
        try {
            // Persist MK in Android Keystore immediately so resume works if interrupted.
            keystoreMasterKeyStore.saveMasterKey(masterKey)

            val metaFile = File(metaDir, EncryptionMeta.FILE_ENCRYPTION_META)
            val dekFile = File(metaDir, EncryptionMeta.FILE_DEK_KEYSET)
            val passphraseFile = File(metaDir, EncryptionMeta.FILE_MK_PASSPHRASE)

            val existingMeta = readEncryptionMeta(metaFile)
            val createdAtUtc = existingMeta?.createdAtUtc ?: System.currentTimeMillis()
            val fingerprint = KeyEnvelopeCrypto.masterKeyFingerprintPrefix(masterKey)

            // Reuse existing DEK keyset when resuming a previous STATE_MIGRATING run.
            keysetBytes = if (
                existingMeta?.migrationState == EncryptionMeta.STATE_MIGRATING &&
                dekFile.exists()
            ) {
                val wrapped = json.decodeFromString<WrappedDekKeyset>(
                    dekFile.readText(StandardCharsets.UTF_8)
                )
                KeyEnvelopeCrypto.unwrapDekKeyset(masterKey, wrapped)
            } else {
                val freshKeyset = KeyEnvelopeCrypto.generateStreamingAeadKeysetBytes()
                val wrappedDek = KeyEnvelopeCrypto.wrapDekKeyset(masterKey, freshKeyset)
                writeTextAtomically(dekFile, json.encodeToString(wrappedDek))
                freshKeyset
            }

            val passphrase = inputData.getString(KEY_PASSPHRASE)?.takeIf { it.isNotEmpty() }
            if (passphrase != null) {
                val wrappedMk = KeyEnvelopeCrypto.wrapMasterKeyWithPassphrase(
                    masterKey = masterKey,
                    passphrase = passphrase
                )
                writeTextAtomically(passphraseFile, json.encodeToString(wrappedMk))
            }

            val migratingMeta = EncryptionMeta(
                mkFingerprintSha256Prefix = fingerprint,
                migrationState = EncryptionMeta.STATE_MIGRATING,
                createdAtUtc = createdAtUtc
            )
            writeTextAtomically(metaFile, json.encodeToString(migratingMeta))

            val tinkCipher = TinkStorageCipher(
                KeyEnvelopeCrypto.parseStreamingAeadKeyset(keysetBytes)
            )

            val migrationResult = EncryptionMigrationEngine.migrateToEncrypted(
                lifeLogRoot = lifeLogRoot,
                journalFile = journalFile,
                cipher = tinkCipher,
                onProgress = { completed, total ->
                    setProgressAsync(
                        workDataOf(
                            KEY_PROGRESS_COMPLETED to completed,
                            KEY_PROGRESS_TOTAL to total
                        )
                    )
                }
            )

            // Mark migration complete, activate runtime Tink cipher, and remove journal.
            val encryptedMeta = migratingMeta.copy(
                migrationState = EncryptionMeta.STATE_ENCRYPTED
            )
            writeTextAtomically(metaFile, json.encodeToString(encryptedMeta))
            delegatingStorageCipher.activateWithKeyset(keysetBytes)

            if (journalFile.exists()) {
                journalFile.delete()
            }

            val prefs = preferencesRepository.preferences.first()
            if (prefs.driveConnected) {
                driveSyncScheduler.syncNow()
            }

            return Result.success(
                workDataOf(
                    KEY_PROGRESS_COMPLETED to migrationResult.totalFiles,
                    KEY_PROGRESS_TOTAL to migrationResult.totalFiles
                )
            )
        } finally {
            masterKey.fill(0)
            keysetBytes?.fill(0)
        }
    }

    private fun runRollback(
        lifeLogRoot: File,
        journalFile: File
    ): Result {
        val metaDir = File(lifeLogRoot, EncryptionMeta.META_DIR_NAME)
        val dekFile = File(metaDir, EncryptionMeta.FILE_DEK_KEYSET)

        val masterKey = resolveMasterKeyForWork()
        var keysetBytes: ByteArray? = null
        try {
            if (masterKey != null && dekFile.exists()) {
                val wrappedDek = json.decodeFromString<WrappedDekKeyset>(
                    dekFile.readText(StandardCharsets.UTF_8)
                )
                keysetBytes = KeyEnvelopeCrypto.unwrapDekKeyset(masterKey, wrappedDek)
                val tinkCipher = TinkStorageCipher(
                    KeyEnvelopeCrypto.parseStreamingAeadKeyset(keysetBytes)
                )

                val rollbackResult = EncryptionMigrationEngine.rollbackToPlaintext(
                    lifeLogRoot = lifeLogRoot,
                    journalFile = journalFile,
                    cipher = tinkCipher,
                    onProgress = { completed, total ->
                        setProgressAsync(
                            workDataOf(
                                KEY_PROGRESS_COMPLETED to completed,
                                KEY_PROGRESS_TOTAL to total
                            )
                        )
                    }
                )

                delegatingStorageCipher.deactivateToNoOp()
                keystoreMasterKeyStore.clearMasterKey()

                return Result.success(
                    workDataOf(
                        KEY_PROGRESS_COMPLETED to rollbackResult.totalFiles,
                        KEY_PROGRESS_TOTAL to rollbackResult.totalFiles
                    )
                )
            }

            // No DEK/MK present: clean up any partial metadata and ensure NoOpCipher is active.
            if (journalFile.exists()) {
                journalFile.delete()
            }
            EncryptionMigrationEngine.cleanupEncryptionMetaFiles(lifeLogRoot)
            delegatingStorageCipher.deactivateToNoOp()
            keystoreMasterKeyStore.clearMasterKey()
            return Result.success()
        } finally {
            masterKey?.fill(0)
            keysetBytes?.fill(0)
        }
    }

    private fun resolveMasterKeyForWork(): ByteArray? {
        val b64 = inputData.getString(KEY_MASTER_KEY_B64)?.takeIf { it.isNotBlank() }
        if (b64 != null) {
            val decoded = runCatching { Base64.getDecoder().decode(b64) }.getOrNull()
            if (decoded != null && decoded.size == KeyEnvelopeCrypto.MASTER_KEY_BYTES) {
                return decoded
            }
        }
        return keystoreMasterKeyStore.loadMasterKey()
    }

    private fun readEncryptionMeta(metaFile: File): EncryptionMeta? {
        if (!metaFile.exists()) return null
        return runCatching {
            json.decodeFromString<EncryptionMeta>(metaFile.readText(StandardCharsets.UTF_8))
        }.getOrNull()
    }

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
        const val UNIQUE_WORK_NAME = "lifeos_encryption_migration"

        const val KEY_MODE = "mode"
        const val KEY_MASTER_KEY_B64 = "master_key_b64"
        const val KEY_PASSPHRASE = "passphrase"
        const val KEY_PROGRESS_COMPLETED = "progress_completed"
        const val KEY_PROGRESS_TOTAL = "progress_total"
        const val KEY_ERROR = "error"

        const val MODE_MIGRATE = "MIGRATE"
        const val MODE_ROLLBACK = "ROLLBACK"

        private const val JOURNAL_DIR_NAME = "lifeos_keystore"
        private const val JOURNAL_FILE_NAME = "migration_journal.json"
    }
}
