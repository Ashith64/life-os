package app.lifeos.security

import android.content.Context
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.model.EventEnvelope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thread-safe [StorageCipher] delegate bound in Hilt.
 *
 * - Delegates to [NoOpCipher] when local encryption is not enabled.
 * - Automatically unlocks and delegates to [TinkStorageCipher] when
 *   `LifeLog/_meta/encryption_meta.json` (`migration_state == ENCRYPTED`),
 *   `LifeLog/_meta/dek_keyset.enc`, and the Keystore-wrapped Master Key are present.
 * - Supports runtime switching via [activateWithKeyset] and [deactivateToNoOp]
 *   for resumable migration, rollback, and new-phone Drive restore.
 */
@Singleton
class DelegatingStorageCipher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val keystoreMasterKeyStore: KeystoreMasterKeyStore,
    private val noOpCipher: NoOpCipher
) : StorageCipher {

    private val json: Json = EventEnvelope.DefaultJson
    private val lock = Any()

    @Volatile
    private var activeTinkCipher: TinkStorageCipher? = null

    @Volatile
    private var initialized: Boolean = false

    init {
        runCatching { ensureInitialized() }
    }

    fun isEncryptedActive(): Boolean {
        ensureInitialized()
        return activeTinkCipher != null
    }

    fun activateWithKeyset(keysetBytes: ByteArray) {
        val handle = KeyEnvelopeCrypto.parseStreamingAeadKeyset(keysetBytes)
        val tinkCipher = TinkStorageCipher(handle)
        synchronized(lock) {
            activeTinkCipher = tinkCipher
            initialized = true
        }
    }

    fun deactivateToNoOp() {
        synchronized(lock) {
            activeTinkCipher = null
            initialized = true
        }
    }

    fun reloadFromStorage(): Boolean {
        synchronized(lock) {
            initialized = false
            activeTinkCipher = null
        }
        ensureInitialized()
        return activeTinkCipher != null
    }

    override fun encrypt(plainBytes: ByteArray, associatedData: ByteArray): ByteArray =
        currentDelegate().encrypt(plainBytes, associatedData)

    override fun decrypt(cipherBytes: ByteArray, associatedData: ByteArray): ByteArray =
        currentDelegate().decrypt(cipherBytes, associatedData)

    override fun wrapOutputStream(
        output: OutputStream,
        associatedData: ByteArray
    ): OutputStream = currentDelegate().wrapOutputStream(output, associatedData)

    override fun wrapInputStream(
        input: InputStream,
        associatedData: ByteArray
    ): InputStream = currentDelegate().wrapInputStream(input, associatedData)

    private fun currentDelegate(): StorageCipher {
        ensureInitialized()
        return activeTinkCipher ?: noOpCipher
    }

    private fun ensureInitialized() {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            activeTinkCipher = tryLoadTinkCipherFromDisk()
            initialized = true
        }
    }

    private fun tryLoadTinkCipherFromDisk(): TinkStorageCipher? {
        val metaDir = File(
            File(context.filesDir, DayMirrorRegenerator.ROOT_DIR_NAME),
            EncryptionMeta.META_DIR_NAME
        )
        val metaFile = File(metaDir, EncryptionMeta.FILE_ENCRYPTION_META)
        val dekFile = File(metaDir, EncryptionMeta.FILE_DEK_KEYSET)
        if (!metaFile.exists() || !dekFile.exists()) return null

        val meta = runCatching {
            json.decodeFromString<EncryptionMeta>(metaFile.readText(StandardCharsets.UTF_8))
        }.getOrNull() ?: return null

        if (meta.migrationState != EncryptionMeta.STATE_ENCRYPTED) return null

        val wrappedDek = runCatching {
            json.decodeFromString<WrappedDekKeyset>(dekFile.readText(StandardCharsets.UTF_8))
        }.getOrNull() ?: return null

        val masterKey = keystoreMasterKeyStore.loadMasterKey() ?: return null
        var keysetBytes: ByteArray? = null
        return try {
            keysetBytes = KeyEnvelopeCrypto.unwrapDekKeyset(masterKey, wrappedDek)
            val handle = KeyEnvelopeCrypto.parseStreamingAeadKeyset(keysetBytes)
            TinkStorageCipher(handle)
        } catch (_: Exception) {
            null
        } finally {
            masterKey.fill(0)
            keysetBytes?.fill(0)
        }
    }
}
