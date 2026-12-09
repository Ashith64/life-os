package app.lifeos.security

import app.lifeos.core.model.EventEnvelope
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Random

class CrossLanguageVectorTest {

    private val json = EventEnvelope.DefaultJson

    @Test
    fun crossLanguageVector_kotlinDecryptsCommittedFixture_andGeneratesIfMissing() {
        val vectorsDir = resolveVectorsDir()
        val wordlist = loadWordlist()

        val masterKey = ByteArray(KeyEnvelopeCrypto.MASTER_KEY_BYTES) { it.toByte() }
        val passphrase = "lifeos-cross-lang-test-2026"
        val words = Bip39Mnemonic.entropyToMnemonic(masterKey, wordlist)
        val expectedFingerprint = KeyEnvelopeCrypto.masterKeyFingerprintPrefix(masterKey)

        val sampleLifeLogDir = File(vectorsDir, "sample_lifelog")
        val expectedPlainDir = File(vectorsDir, "expected_plain")

        val relJsonl = "days/2026-12-10/events_screen.jsonl"
        val relMedia = "days/2026-12-10/media/sample.bin"

        val metaFile = File(sampleLifeLogDir, "${EncryptionMeta.META_DIR_NAME}/${EncryptionMeta.FILE_ENCRYPTION_META}")
        val dekFile = File(sampleLifeLogDir, "${EncryptionMeta.META_DIR_NAME}/${EncryptionMeta.FILE_DEK_KEYSET}")
        val passFile = File(sampleLifeLogDir, "${EncryptionMeta.META_DIR_NAME}/${EncryptionMeta.FILE_MK_PASSPHRASE}")

        if (!metaFile.exists() || !dekFile.exists() || !passFile.exists()) {
            generateFixture(
                masterKey = masterKey,
                passphrase = passphrase,
                fingerprint = expectedFingerprint,
                sampleLifeLogDir = sampleLifeLogDir,
                expectedPlainDir = expectedPlainDir,
                relJsonl = relJsonl,
                relMedia = relMedia,
                metaFile = metaFile,
                dekFile = dekFile,
                passFile = passFile
            )
        }

        // Always verify committed fixture on disk using Kotlin primitives
        assertTrue("Expected encryption_meta.json at ${metaFile.absolutePath}", metaFile.exists())
        assertTrue("Expected dek_keyset.enc at ${dekFile.absolutePath}", dekFile.exists())
        assertTrue("Expected mk_passphrase.enc at ${passFile.absolutePath}", passFile.exists())

        val meta = json.decodeFromString<EncryptionMeta>(metaFile.readText(StandardCharsets.UTF_8))
        assertEquals(EncryptionMeta.CURRENT_FORMAT_VERSION, meta.formatVersion)
        assertEquals(expectedFingerprint, meta.mkFingerprintSha256Prefix)
        assertEquals(EncryptionMeta.STATE_ENCRYPTED, meta.migrationState)

        // 1. Decode MK from 24-word BIP-39 phrase and verify fingerprint
        val decodedFromPhrase = Bip39Mnemonic.mnemonicToEntropy(words, wordlist)
        assertArrayEquals(masterKey, decodedFromPhrase)
        assertEquals(expectedFingerprint, KeyEnvelopeCrypto.masterKeyFingerprintPrefix(decodedFromPhrase))

        // 2. Unwrap MK via passphrase wrapper and verify equality
        val wrappedPass = json.decodeFromString<WrappedMasterKeyPassphrase>(
            passFile.readText(StandardCharsets.UTF_8)
        )
        val decodedFromPassphrase = KeyEnvelopeCrypto.unwrapMasterKeyWithPassphrase(passphrase, wrappedPass)
        assertArrayEquals(masterKey, decodedFromPassphrase)

        // 3. Unwrap DEK keyset with MK, construct TinkStorageCipher, and decrypt day files with path AAD
        val wrappedDek = json.decodeFromString<WrappedDekKeyset>(
            dekFile.readText(StandardCharsets.UTF_8)
        )
        val keysetBytes = KeyEnvelopeCrypto.unwrapDekKeyset(decodedFromPhrase, wrappedDek)
        val keysetHandle = KeyEnvelopeCrypto.parseStreamingAeadKeyset(keysetBytes)
        assertNotNull(keysetHandle)
        val cipher = TinkStorageCipher(keysetHandle)

        val decryptedJsonl = cipher.decrypt(
            File(sampleLifeLogDir, relJsonl).readBytes(),
            relJsonl.toByteArray(StandardCharsets.UTF_8)
        )
        val expectedJsonl = File(expectedPlainDir, relJsonl).readBytes()
        assertArrayEquals(expectedJsonl, decryptedJsonl)

        val decryptedMedia = cipher.decrypt(
            File(sampleLifeLogDir, relMedia).readBytes(),
            relMedia.toByteArray(StandardCharsets.UTF_8)
        )
        val expectedMedia = File(expectedPlainDir, relMedia).readBytes()
        assertArrayEquals(expectedMedia, decryptedMedia)
    }

    private fun generateFixture(
        masterKey: ByteArray,
        passphrase: String,
        fingerprint: String,
        sampleLifeLogDir: File,
        expectedPlainDir: File,
        relJsonl: String,
        relMedia: String,
        metaFile: File,
        dekFile: File,
        passFile: File
    ) {
        sampleLifeLogDir.mkdirs()
        expectedPlainDir.mkdirs()

        val keysetBytes = KeyEnvelopeCrypto.generateStreamingAeadKeysetBytes()
        val wrappedDek = KeyEnvelopeCrypto.wrapDekKeyset(masterKey, keysetBytes)
        val wrappedPass = KeyEnvelopeCrypto.wrapMasterKeyWithPassphrase(masterKey, passphrase)
        val meta = EncryptionMeta(
            mkFingerprintSha256Prefix = fingerprint,
            migrationState = EncryptionMeta.STATE_ENCRYPTED,
            createdAtUtc = 1_765_320_000_000L
        )

        metaFile.parentFile?.mkdirs()
        metaFile.writeText(json.encodeToString(meta), StandardCharsets.UTF_8)
        dekFile.writeText(json.encodeToString(wrappedDek), StandardCharsets.UTF_8)
        passFile.writeText(json.encodeToString(wrappedPass), StandardCharsets.UTF_8)

        val plainJsonlBytes = (
            """{"id":"vec-ev-1","ts_utc":1765320000000,"tz_offset_min":330,"local_date":"2026-12-10","stream":"screen","type":"SCREEN_INTERACTIVE","payload":{"package_name":"android"},"source":"usage_stats","schema_version":1,"app_version":"0.1.0-alpha01"}""" +
                "\n" +
                """{"id":"vec-ev-2","ts_utc":1765320060000,"tz_offset_min":330,"local_date":"2026-12-10","stream":"screen","type":"KEYGUARD_HIDDEN","payload":{"package_name":"android"},"source":"usage_stats","schema_version":1,"app_version":"0.1.0-alpha01"}""" +
                "\n"
            ).toByteArray(StandardCharsets.UTF_8)

        val plainMediaBytes = ByteArray(16 * 1024).also { Random(20261210L).nextBytes(it) }

        val plainJsonlFile = File(expectedPlainDir, relJsonl).apply {
            parentFile?.mkdirs()
            writeBytes(plainJsonlBytes)
        }
        val plainMediaFile = File(expectedPlainDir, relMedia).apply {
            parentFile?.mkdirs()
            writeBytes(plainMediaBytes)
        }

        val cipher = TinkStorageCipher(KeyEnvelopeCrypto.parseStreamingAeadKeyset(keysetBytes))
        File(sampleLifeLogDir, relJsonl).apply {
            parentFile?.mkdirs()
            writeBytes(cipher.encrypt(plainJsonlFile.readBytes(), relJsonl.toByteArray(StandardCharsets.UTF_8)))
        }
        File(sampleLifeLogDir, relMedia).apply {
            parentFile?.mkdirs()
            writeBytes(cipher.encrypt(plainMediaFile.readBytes(), relMedia.toByteArray(StandardCharsets.UTF_8)))
        }
    }

    private fun resolveVectorsDir(): File {
        val candidates = listOf(
            File("tools/recovery/test_vectors"),
            File("../tools/recovery/test_vectors")
        )
        return candidates.firstOrNull { it.parentFile?.exists() == true }
            ?: candidates.first()
    }

    private fun loadWordlist(): List<String> {
        val candidates = listOf(
            File("src/main/res/raw/bip39_english.txt"),
            File("app/src/main/res/raw/bip39_english.txt")
        )
        val file = candidates.firstOrNull { it.exists() && it.isFile }
            ?: error("Could not locate bip39_english.txt")
        return file.inputStream().use { Bip39Mnemonic.loadWordlist(it) }
    }
}
