package app.lifeos.security

import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import org.bouncycastle.crypto.generators.SCrypt
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure Kotlin/JVM cryptographic envelope helper for Life OS key hierarchy:
 * - 256-bit Master Key (MK) generation & SHA-256 fingerprint prefix
 * - Tink `AES256_GCM_HKDF_4KB` `StreamingAead` proto keyset generation & parsing
 * - AES-256-GCM wrapping/unwrapping of the Tink DEK keyset using MK
 * - BouncyCastle `scrypt` + AES-256-GCM wrapping/unwrapping of MK using a user passphrase
 */
object KeyEnvelopeCrypto {

    const val MASTER_KEY_BYTES = 32
    const val GCM_IV_BYTES = 12
    const val GCM_TAG_BITS = 128
    const val SCRYPT_SALT_BYTES = 16
    const val TINK_STREAMING_TEMPLATE_NAME = "AES256_GCM_HKDF_4KB"

    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val FINGERPRINT_HEX_LENGTH = 16
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    private val secureRandom = SecureRandom()
    private val tinkRegistered = AtomicBoolean(false)

    fun ensureTinkRegistered() {
        if (tinkRegistered.compareAndSet(false, true)) {
            StreamingAeadConfig.register()
        }
    }

    fun generateMasterKey(): ByteArray {
        val key = ByteArray(MASTER_KEY_BYTES)
        secureRandom.nextBytes(key)
        return key
    }

    fun masterKeyFingerprintPrefix(masterKey: ByteArray): String {
        require(masterKey.size == MASTER_KEY_BYTES) {
            "Master key must be $MASTER_KEY_BYTES bytes, was ${masterKey.size}."
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(masterKey)
        val hex = StringBuilder(FINGERPRINT_HEX_LENGTH)
        val bytesNeeded = FINGERPRINT_HEX_LENGTH / 2
        for (i in 0 until bytesNeeded) {
            val value = digest[i].toInt() and 0xFF
            hex.append(HEX_CHARS[value ushr 4])
            hex.append(HEX_CHARS[value and 0x0F])
        }
        return hex.toString()
    }

    fun generateStreamingAeadKeysetBytes(): ByteArray {
        ensureTinkRegistered()
        val handle = KeysetHandle.generateNew(KeyTemplates.get(TINK_STREAMING_TEMPLATE_NAME))
        return TinkProtoKeysetFormat.serializeKeyset(handle, InsecureSecretKeyAccess.get())
    }

    fun parseStreamingAeadKeyset(keysetBytes: ByteArray): KeysetHandle {
        ensureTinkRegistered()
        require(keysetBytes.isNotEmpty()) { "Keyset bytes must not be empty." }
        return TinkProtoKeysetFormat.parseKeyset(keysetBytes, InsecureSecretKeyAccess.get())
    }

    fun wrapDekKeyset(
        masterKey: ByteArray,
        keysetBytes: ByteArray
    ): WrappedDekKeyset {
        require(masterKey.size == MASTER_KEY_BYTES) {
            "Master key must be $MASTER_KEY_BYTES bytes, was ${masterKey.size}."
        }
        require(keysetBytes.isNotEmpty()) { "Keyset bytes must not be empty." }

        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val aadBytes = WrappedDekKeyset.DEFAULT_AAD.toByteArray(StandardCharsets.UTF_8)
        val ciphertext = aesGcmEncrypt(
            key = masterKey,
            iv = iv,
            plaintext = keysetBytes,
            aad = aadBytes
        )

        val encoder = Base64.getEncoder()
        return WrappedDekKeyset(
            version = WrappedDekKeyset.CURRENT_VERSION,
            alg = WrappedDekKeyset.ALG_AES_256_GCM,
            aad = WrappedDekKeyset.DEFAULT_AAD,
            ivB64 = encoder.encodeToString(iv),
            ciphertextB64 = encoder.encodeToString(ciphertext)
        )
    }

    fun unwrapDekKeyset(
        masterKey: ByteArray,
        wrapped: WrappedDekKeyset
    ): ByteArray {
        require(masterKey.size == MASTER_KEY_BYTES) {
            "Master key must be $MASTER_KEY_BYTES bytes, was ${masterKey.size}."
        }
        require(wrapped.version == WrappedDekKeyset.CURRENT_VERSION) {
            "Unsupported wrapped DEK version: ${wrapped.version}"
        }
        require(wrapped.alg == WrappedDekKeyset.ALG_AES_256_GCM) {
            "Unsupported wrapped DEK algorithm: ${wrapped.alg}"
        }

        val decoder = Base64.getDecoder()
        val iv = decoder.decode(wrapped.ivB64)
        require(iv.size == GCM_IV_BYTES) { "Expected $GCM_IV_BYTES-byte IV, was ${iv.size}." }
        val ciphertext = decoder.decode(wrapped.ciphertextB64)
        val aadBytes = wrapped.aad.toByteArray(StandardCharsets.UTF_8)

        return aesGcmDecrypt(
            key = masterKey,
            iv = iv,
            ciphertext = ciphertext,
            aad = aadBytes
        )
    }

    fun deriveScryptKek(
        passphrase: String,
        salt: ByteArray,
        params: ScryptParams = ScryptParams()
    ): ByteArray {
        require(passphrase.isNotEmpty()) { "Passphrase must not be empty." }
        require(salt.isNotEmpty()) { "scrypt salt must not be empty." }

        val passphraseBytes = passphrase.toByteArray(StandardCharsets.UTF_8)
        return try {
            SCrypt.generate(
                passphraseBytes,
                salt,
                params.n,
                params.r,
                params.p,
                params.dkLen
            )
        } finally {
            passphraseBytes.fill(0)
        }
    }

    fun wrapMasterKeyWithPassphrase(
        masterKey: ByteArray,
        passphrase: String,
        params: ScryptParams = ScryptParams()
    ): WrappedMasterKeyPassphrase {
        require(masterKey.size == MASTER_KEY_BYTES) {
            "Master key must be $MASTER_KEY_BYTES bytes, was ${masterKey.size}."
        }
        require(passphrase.isNotEmpty()) { "Passphrase must not be empty." }

        val salt = ByteArray(SCRYPT_SALT_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val aadBytes = WrappedMasterKeyPassphrase.DEFAULT_AAD.toByteArray(StandardCharsets.UTF_8)

        val kek = deriveScryptKek(passphrase = passphrase, salt = salt, params = params)
        val ciphertext = try {
            aesGcmEncrypt(
                key = kek,
                iv = iv,
                plaintext = masterKey,
                aad = aadBytes
            )
        } finally {
            kek.fill(0)
        }

        val encoder = Base64.getEncoder()
        return WrappedMasterKeyPassphrase(
            version = WrappedMasterKeyPassphrase.CURRENT_VERSION,
            kdf = WrappedMasterKeyPassphrase.KDF_SCRYPT,
            kdfParams = params,
            saltB64 = encoder.encodeToString(salt),
            alg = WrappedDekKeyset.ALG_AES_256_GCM,
            aad = WrappedMasterKeyPassphrase.DEFAULT_AAD,
            ivB64 = encoder.encodeToString(iv),
            ciphertextB64 = encoder.encodeToString(ciphertext)
        )
    }

    fun unwrapMasterKeyWithPassphrase(
        passphrase: String,
        wrapped: WrappedMasterKeyPassphrase
    ): ByteArray {
        require(passphrase.isNotEmpty()) { "Passphrase must not be empty." }
        require(wrapped.version == WrappedMasterKeyPassphrase.CURRENT_VERSION) {
            "Unsupported passphrase wrapper version: ${wrapped.version}"
        }
        require(wrapped.kdf == WrappedMasterKeyPassphrase.KDF_SCRYPT) {
            "Unsupported KDF: ${wrapped.kdf}"
        }
        require(wrapped.alg == WrappedDekKeyset.ALG_AES_256_GCM) {
            "Unsupported algorithm: ${wrapped.alg}"
        }

        val decoder = Base64.getDecoder()
        val salt = decoder.decode(wrapped.saltB64)
        val iv = decoder.decode(wrapped.ivB64)
        require(iv.size == GCM_IV_BYTES) { "Expected $GCM_IV_BYTES-byte IV, was ${iv.size}." }
        val ciphertext = decoder.decode(wrapped.ciphertextB64)
        val aadBytes = wrapped.aad.toByteArray(StandardCharsets.UTF_8)

        val kek = deriveScryptKek(
            passphrase = passphrase,
            salt = salt,
            params = wrapped.kdfParams
        )
        return try {
            val masterKey = aesGcmDecrypt(
                key = kek,
                iv = iv,
                ciphertext = ciphertext,
                aad = aadBytes
            )
            require(masterKey.size == MASTER_KEY_BYTES) {
                "Unwrapped master key length mismatch: ${masterKey.size}"
            }
            masterKey
        } finally {
            kek.fill(0)
        }
    }

    private fun aesGcmEncrypt(
        key: ByteArray,
        iv: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray
    ): ByteArray {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        return cipher.doFinal(plaintext)
    }

    private fun aesGcmDecrypt(
        key: ByteArray,
        iv: ByteArray,
        ciphertext: ByteArray,
        aad: ByteArray
    ): ByteArray {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        return cipher.doFinal(ciphertext)
    }
}
