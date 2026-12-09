package app.lifeos.security

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class EncryptionMeta(
    @SerialName("format_version")
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    @SerialName("cipher_suite")
    val cipherSuite: String = CIPHER_SUITE_TINK_AES256_GCM_HKDF_4KB,
    @SerialName("mk_fingerprint_sha256_prefix")
    val mkFingerprintSha256Prefix: String,
    @SerialName("migration_state")
    val migrationState: String,
    @SerialName("created_at_utc")
    val createdAtUtc: Long
) {
    companion object {
        const val CURRENT_FORMAT_VERSION = 1
        const val CIPHER_SUITE_TINK_AES256_GCM_HKDF_4KB = "TINK_AES256_GCM_HKDF_4KB"

        const val STATE_UNENCRYPTED = "UNENCRYPTED"
        const val STATE_MIGRATING = "MIGRATING"
        const val STATE_ENCRYPTED = "ENCRYPTED"

        const val META_DIR_NAME = "_meta"
        const val FILE_ENCRYPTION_META = "encryption_meta.json"
        const val FILE_DEK_KEYSET = "dek_keyset.enc"
        const val FILE_MK_PASSPHRASE = "mk_passphrase.enc"
    }
}

@Serializable
data class WrappedDekKeyset(
    @SerialName("version")
    val version: Int = CURRENT_VERSION,
    @SerialName("alg")
    val alg: String = ALG_AES_256_GCM,
    @SerialName("aad")
    val aad: String = DEFAULT_AAD,
    @SerialName("iv_b64")
    val ivB64: String,
    @SerialName("ciphertext_b64")
    val ciphertextB64: String
) {
    companion object {
        const val CURRENT_VERSION = 1
        const val ALG_AES_256_GCM = "AES-256-GCM"
        const val DEFAULT_AAD = "lifeos-dek-keyset-v1"
    }
}

@Serializable
data class ScryptParams(
    @SerialName("n")
    val n: Int = DEFAULT_N,
    @SerialName("r")
    val r: Int = DEFAULT_R,
    @SerialName("p")
    val p: Int = DEFAULT_P,
    @SerialName("dk_len")
    val dkLen: Int = DEFAULT_DK_LEN
) {
    init {
        require(n > 1 && (n and (n - 1)) == 0) { "scrypt N must be a power of 2 > 1, was $n" }
        require(r > 0) { "scrypt r must be positive, was $r" }
        require(p > 0) { "scrypt p must be positive, was $p" }
        require(dkLen == 32) { "scrypt dk_len must be 32 bytes for AES-256, was $dkLen" }
    }

    companion object {
        const val DEFAULT_N = 32768
        const val DEFAULT_R = 8
        const val DEFAULT_P = 1
        const val DEFAULT_DK_LEN = 32
    }
}

@Serializable
data class WrappedMasterKeyPassphrase(
    @SerialName("version")
    val version: Int = CURRENT_VERSION,
    @SerialName("kdf")
    val kdf: String = KDF_SCRYPT,
    @SerialName("kdf_params")
    val kdfParams: ScryptParams = ScryptParams(),
    @SerialName("salt_b64")
    val saltB64: String,
    @SerialName("alg")
    val alg: String = WrappedDekKeyset.ALG_AES_256_GCM,
    @SerialName("aad")
    val aad: String = DEFAULT_AAD,
    @SerialName("iv_b64")
    val ivB64: String,
    @SerialName("ciphertext_b64")
    val ciphertextB64: String
) {
    companion object {
        const val CURRENT_VERSION = 1
        const val KDF_SCRYPT = "scrypt"
        const val DEFAULT_AAD = "lifeos-mk-passphrase-v1"
    }
}
