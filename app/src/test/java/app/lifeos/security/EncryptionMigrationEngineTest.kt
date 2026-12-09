package app.lifeos.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Random

class EncryptionMigrationEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var cipher: TinkStorageCipher

    @Before
    fun setUp() {
        val keysetBytes = KeyEnvelopeCrypto.generateStreamingAeadKeysetBytes()
        val handle = KeyEnvelopeCrypto.parseStreamingAeadKeyset(keysetBytes)
        cipher = TinkStorageCipher(handle)
    }

    @Test
    fun migrateToEncrypted_encryptsTextAndBinaryMediaFilesWithPathAad() {
        val lifeLogRoot = tempFolder.newFolder("LifeLog")
        val journalFile = File(tempFolder.root, "migration_journal.json")

        val jsonRelPath = "days/2026-12-10/tasks.json"
        val jsonPlain = """{"schema_version":1,"tasks":[{"title":"Ship encryption"}]}"""
            .toByteArray(StandardCharsets.UTF_8)
        writeFile(lifeLogRoot, jsonRelPath, jsonPlain)

        val mediaRelPath = "days/2026-12-10/media/photo_120000.webp"
        val mediaPlain = ByteArray(48 * 1024).also { Random(123L).nextBytes(it) }
        writeFile(lifeLogRoot, mediaRelPath, mediaPlain)

        // Dotfile temp files must be ignored
        writeFile(lifeLogRoot, "days/2026-12-10/.ignored.tmp", "temp".toByteArray(StandardCharsets.UTF_8))

        val progressEvents = mutableListOf<Pair<Int, Int>>()
        val result = EncryptionMigrationEngine.migrateToEncrypted(
            lifeLogRoot = lifeLogRoot,
            journalFile = journalFile,
            cipher = cipher,
            onProgress = { completed, total -> progressEvents.add(completed to total) }
        )

        assertEquals(2, result.totalFiles)
        assertEquals(2, result.processedFiles)
        assertEquals(0, result.skippedAlreadyMigrated)
        assertEquals(listOf(0 to 2, 1 to 2, 2 to 2), progressEvents)

        // Verify on-disk bytes are ciphertext and decrypt cleanly with exact relative-path AAD
        val encJson = File(lifeLogRoot, jsonRelPath).readBytes()
        assertFalse(jsonPlain.contentEquals(encJson))
        assertArrayEquals(
            jsonPlain,
            cipher.decrypt(encJson, jsonRelPath.toByteArray(StandardCharsets.UTF_8))
        )

        val encMedia = File(lifeLogRoot, mediaRelPath).readBytes()
        assertFalse(mediaPlain.contentEquals(encMedia))
        assertArrayEquals(
            mediaPlain,
            cipher.decrypt(encMedia, mediaRelPath.toByteArray(StandardCharsets.UTF_8))
        )
    }

    @Test
    fun migrateToEncrypted_resumesAfterSimulatedCrashWithoutDoubleEncrypting() {
        val lifeLogRoot = tempFolder.newFolder("LifeLogResume")
        val journalFile = File(tempFolder.root, "resume_journal.json")

        val path1 = "days/2026-12-09/events_screen.jsonl"
        val plain1 = """{"id":"ev-1"}""".toByteArray(StandardCharsets.UTF_8)
        writeFile(lifeLogRoot, path1, plain1)

        val path2 = "days/2026-12-10/journal.json"
        val plain2 = """{"free_text":"day two"}""".toByteArray(StandardCharsets.UTF_8)
        writeFile(lifeLogRoot, path2, plain2)

        // Simulate crash immediately after the first file finishes encrypting
        var crashed = false
        try {
            EncryptionMigrationEngine.migrateToEncrypted(
                lifeLogRoot = lifeLogRoot,
                journalFile = journalFile,
                cipher = cipher,
                onProgress = { completed, _ ->
                    if (completed == 1) {
                        throw IllegalStateException("Simulated power loss after file 1")
                    }
                }
            )
        } catch (_: IllegalStateException) {
            crashed = true
        }
        assertTrue("Expected simulated crash", crashed)

        val file1CipherAfterCrash = File(lifeLogRoot, path1).readBytes()
        assertTrue("Journal must persist progress before crash", journalFile.exists())

        // Resume migration
        val resumeResult = EncryptionMigrationEngine.migrateToEncrypted(
            lifeLogRoot = lifeLogRoot,
            journalFile = journalFile,
            cipher = cipher
        )

        assertEquals(2, resumeResult.totalFiles)
        assertEquals(1, resumeResult.processedFiles)
        assertEquals(1, resumeResult.skippedAlreadyMigrated)

        // File 1 must be byte-for-byte unchanged (never double-encrypted) and both decrypt cleanly
        assertArrayEquals(file1CipherAfterCrash, File(lifeLogRoot, path1).readBytes())
        assertArrayEquals(
            plain1,
            cipher.decrypt(File(lifeLogRoot, path1).readBytes(), path1.toByteArray(StandardCharsets.UTF_8))
        )
        assertArrayEquals(
            plain2,
            cipher.decrypt(File(lifeLogRoot, path2).readBytes(), path2.toByteArray(StandardCharsets.UTF_8))
        )
    }

    @Test
    fun rollbackToPlaintext_restoresOriginalPlaintextAndCleansMetaAndJournal() {
        val lifeLogRoot = tempFolder.newFolder("LifeLogRollback")
        val journalFile = File(tempFolder.root, "rollback_journal.json")

        val path1 = "days/2026-12-10/rollup.json"
        val plain1 = """{"local_date":"2026-12-10","step_count":5432}""".toByteArray(StandardCharsets.UTF_8)
        writeFile(lifeLogRoot, path1, plain1)

        val path2 = "days/2026-12-10/media/clip.mp4"
        val plain2 = ByteArray(24 * 1024).also { Random(555L).nextBytes(it) }
        writeFile(lifeLogRoot, path2, plain2)

        // Create _meta/ encryption files to verify rollback deletes them
        val metaDir = File(lifeLogRoot, EncryptionMeta.META_DIR_NAME).apply { mkdirs() }
        val metaFile = File(metaDir, EncryptionMeta.FILE_ENCRYPTION_META).apply { writeText("{}") }
        val dekFile = File(metaDir, EncryptionMeta.FILE_DEK_KEYSET).apply { writeText("{}") }
        val passFile = File(metaDir, EncryptionMeta.FILE_MK_PASSPHRASE).apply { writeText("{}") }

        EncryptionMigrationEngine.migrateToEncrypted(
            lifeLogRoot = lifeLogRoot,
            journalFile = journalFile,
            cipher = cipher
        )
        assertFalse(plain1.contentEquals(File(lifeLogRoot, path1).readBytes()))
        assertFalse(plain2.contentEquals(File(lifeLogRoot, path2).readBytes()))

        val rollbackResult = EncryptionMigrationEngine.rollbackToPlaintext(
            lifeLogRoot = lifeLogRoot,
            journalFile = journalFile,
            cipher = cipher
        )

        assertEquals(2, rollbackResult.totalFiles)
        assertEquals(2, rollbackResult.processedFiles)
        assertEquals(0, rollbackResult.skippedAlreadyMigrated)

        // Exact original plaintext restored
        assertArrayEquals(plain1, File(lifeLogRoot, path1).readBytes())
        assertArrayEquals(plain2, File(lifeLogRoot, path2).readBytes())

        // Journal and encryption _meta files removed
        assertFalse(journalFile.exists())
        assertFalse(metaFile.exists())
        assertFalse(dekFile.exists())
        assertFalse(passFile.exists())
    }

    private fun writeFile(root: File, relativePath: String, bytes: ByteArray) {
        val file = File(root, relativePath)
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
    }
}
