package app.lifeos.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.lifeos.core.model.EventEnvelope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class KeystoreWrappedMasterKeyBlob(
    @SerialName("version")
    val version: Int = 1,
    @SerialName("iv_b64")
    val ivB64: String,
    @SerialName("ciphertext_b64")
    val ciphertextB64: String
)

/**
 * Stores the 256-bit Master Key locally wrapped by a hardware-backed Android Keystore
 * AES-256-GCM key.
 *
 * Security & background-reliability invariants:
 * - Stored in `noBackupFilesDir/lifeos_keystore/mk_keystore.enc` — completely outside `LifeLog/`
 *   so it is never synced to Google Drive or bundled into SAF exports.
 * - Keystore key does NOT require per-operation biometric auth so background WorkManager
 *   collectors and services can encrypt day files while the screen is locked.
 */
@Singleton
class KeystoreMasterKeyStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json: Json = EventEnvelope.DefaultJson
    private val lock = Any()

    private val storageFile: File
        get() = File(File(context.noBackupFilesDir, LOCAL_DIR_NAME), LOCAL_FILE_NAME)

    fun hasMasterKey(): Boolean = synchronized(lock) {
        storageFile.exists() && storageFile.length() > 0L
    }

    fun saveMasterKey(masterKey: ByteArray) = synchronized(lock) {
        require(masterKey.size == KeyEnvelopeCrypto.MASTER_KEY_BYTES) {
            "Master key must be ${KeyEnvelopeCrypto.MASTER_KEY_BYTES} bytes, was ${masterKey.size}."
        }

        val wrappingKey = getOrCreateKeystoreKey()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey)
        cipher.updateAAD(KEYSTORE_AAD)

        val iv = cipher.iv
        val ciphertext = cipher.doFinal(masterKey)

        val encoder = Base64.getEncoder()
        val blob = KeystoreWrappedMasterKeyBlob(
            version = 1,
            ivB64 = encoder.encodeToString(iv),
            ciphertextB64 = encoder.encodeToString(ciphertext)
        )
        val serialized = json.encodeToString(blob).toByteArray(StandardCharsets.UTF_8)

        val targetFile = storageFile
        val parentDir = targetFile.parentFile
        if (parentDir != null && !parentDir.exists()) {
            parentDir.mkdirs()
        }

        val tempFile = File(parentDir, ".${targetFile.name}.tmp")
        try {
            tempFile.outputStream().use { out ->
                out.write(serialized)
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

    fun loadMasterKey(): ByteArray? = synchronized(lock) {
        val file = storageFile
        if (!file.exists() || file.length() == 0L) return null

        val wrappingKey = loadExistingKeystoreKey() ?: return null
        val blob = runCatching {
            val raw = file.readText(StandardCharsets.UTF_8)
            json.decodeFromString<KeystoreWrappedMasterKeyBlob>(raw)
        }.getOrNull() ?: return null

        return runCatching {
            val decoder = Base64.getDecoder()
            val iv = decoder.decode(blob.ivB64)
            val ciphertext = decoder.decode(blob.ciphertextB64)

            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                wrappingKey,
                GCMParameterSpec(KeyEnvelopeCrypto.GCM_TAG_BITS, iv)
            )
            cipher.updateAAD(KEYSTORE_AAD)
            val plain = cipher.doFinal(ciphertext)
            if (plain.size == KeyEnvelopeCrypto.MASTER_KEY_BYTES) plain else null
        }.getOrNull()
    }

    fun clearMasterKey() = synchronized(lock) {
        if (storageFile.exists()) {
            storageFile.delete()
        }
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS)
            }
        }
    }

    private fun loadExistingKeystoreKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun getOrCreateKeystoreKey(): SecretKey {
        loadExistingKeystoreKey()?.let { return it }

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE_PROVIDER
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "lifeos_master_key_wrapper_v1"
        const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        const val LOCAL_DIR_NAME = "lifeos_keystore"
        const val LOCAL_FILE_NAME = "mk_keystore.enc"
        val KEYSTORE_AAD: ByteArray = "lifeos-keystore-mk-v1".toByteArray(StandardCharsets.UTF_8)
    }
}
