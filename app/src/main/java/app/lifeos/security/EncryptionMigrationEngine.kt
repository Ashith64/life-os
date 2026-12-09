package app.lifeos.security

import app.lifeos.core.model.EventEnvelope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

@Serializable
data class MigrationJournal(
    @SerialName("version")
    val version: Int = 1,
    @SerialName("migrated_paths")
    val migratedPaths: MutableSet<String> = linkedSetOf()
)

data class MigrationResult(
    val totalFiles: Int,
    val processedFiles: Int,
    val skippedAlreadyMigrated: Int
)

/**
 * Pure Kotlin/JVM resumable local migration engine for `LifeLog/days/`.
 *
 * - Streams files in bounded 8 KiB chunks so large media attachments never load fully into RAM.
 * - Uses canonical relative path (`days/...` with `/` separators) as UTF-8 Tink AAD.
 * - Verifies every encrypted temp file by streaming decryption before atomic replacement.
 * - Atomically updates [MigrationJournal] after each file so interrupted migrations resume
 *   cleanly without double-encrypting already migrated files.
 */
object EncryptionMigrationEngine {

    private const val DAYS_DIR_NAME = "days"
    private const val IO_BUFFER_BYTES = 8 * 1024
    private val json: Json = EventEnvelope.DefaultJson

    fun migrateToEncrypted(
        lifeLogRoot: File,
        journalFile: File,
        cipher: TinkStorageCipher,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): MigrationResult {
        val allTargets = collectDayFiles(lifeLogRoot)
        val journal = readJournal(journalFile)
        val total = allTargets.size

        var completed = 0
        var processed = 0
        var skipped = 0

        onProgress(0, total)

        for ((relativePath, targetFile) in allTargets) {
            if (relativePath in journal.migratedPaths) {
                skipped++
                completed++
                onProgress(completed, total)
                continue
            }

            encryptSingleFileAtomically(
                targetFile = targetFile,
                relativePath = relativePath,
                cipher = cipher
            )

            journal.migratedPaths.add(relativePath)
            writeJournalAtomically(journalFile, journal)

            processed++
            completed++
            onProgress(completed, total)
        }

        return MigrationResult(
            totalFiles = total,
            processedFiles = processed,
            skippedAlreadyMigrated = skipped
        )
    }

    fun rollbackToPlaintext(
        lifeLogRoot: File,
        journalFile: File,
        cipher: TinkStorageCipher,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): MigrationResult {
        val journal = readJournal(journalFile)
        val pathsToRestore = journal.migratedPaths.toList().sorted()
        val total = pathsToRestore.size

        var completed = 0
        var processed = 0
        var skipped = 0

        onProgress(0, total)

        for (relativePath in pathsToRestore) {
            val targetFile = resolveSafeChild(lifeLogRoot, relativePath)
            if (targetFile == null || !targetFile.exists() || !targetFile.isFile) {
                journal.migratedPaths.remove(relativePath)
                writeJournalAtomically(journalFile, journal)
                skipped++
                completed++
                onProgress(completed, total)
                continue
            }

            decryptSingleFileAtomically(
                targetFile = targetFile,
                relativePath = relativePath,
                cipher = cipher
            )

            journal.migratedPaths.remove(relativePath)
            writeJournalAtomically(journalFile, journal)

            processed++
            completed++
            onProgress(completed, total)
        }

        if (journalFile.exists()) {
            journalFile.delete()
        }

        cleanupEncryptionMetaFiles(lifeLogRoot)

        return MigrationResult(
            totalFiles = total,
            processedFiles = processed,
            skippedAlreadyMigrated = skipped
        )
    }

    fun cleanupEncryptionMetaFiles(lifeLogRoot: File) {
        val metaDir = File(lifeLogRoot, EncryptionMeta.META_DIR_NAME)
        val metaFiles = listOf(
            File(metaDir, EncryptionMeta.FILE_ENCRYPTION_META),
            File(metaDir, EncryptionMeta.FILE_DEK_KEYSET),
            File(metaDir, EncryptionMeta.FILE_MK_PASSPHRASE)
        )
        for (file in metaFiles) {
            if (file.exists()) {
                file.delete()
            }
        }
    }

    private fun encryptSingleFileAtomically(
        targetFile: File,
        relativePath: String,
        cipher: TinkStorageCipher
    ) {
        val aad = relativePath.toByteArray(StandardCharsets.UTF_8)
        val parentDir = targetFile.parentFile
            ?: throw IOException("Target file has no parent directory: $relativePath")
        val tempFile = File(parentDir, ".${targetFile.name}.enc.tmp")
        val buffer = ByteArray(IO_BUFFER_BYTES)

        try {
            FileInputStream(targetFile).buffered(IO_BUFFER_BYTES).use { plainIn ->
                FileOutputStream(tempFile).use { fos ->
                    BufferedOutputStream(fos, IO_BUFFER_BYTES).use { bufferedOut ->
                        cipher.wrapOutputStream(bufferedOut, aad).use { encOut ->
                            while (true) {
                                val read = plainIn.read(buffer)
                                if (read <= 0) break
                                encOut.write(buffer, 0, read)
                            }
                            encOut.flush()
                        }
                        bufferedOut.flush()
                    }
                }
            }

            // Verify the encrypted file decrypts cleanly end-to-end before replacing original.
            FileInputStream(tempFile).buffered(IO_BUFFER_BYTES).use { rawIn ->
                cipher.wrapInputStream(rawIn, aad).use { decIn ->
                    while (decIn.read(buffer) > 0) {
                        // Drain stream to verify header and all GCM segment tags.
                    }
                }
            }

            moveAtomically(tempFile, targetFile)
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }
    }

    private fun decryptSingleFileAtomically(
        targetFile: File,
        relativePath: String,
        cipher: TinkStorageCipher
    ) {
        val aad = relativePath.toByteArray(StandardCharsets.UTF_8)
        val parentDir = targetFile.parentFile
            ?: throw IOException("Target file has no parent directory: $relativePath")
        val tempFile = File(parentDir, ".${targetFile.name}.dec.tmp")
        val buffer = ByteArray(IO_BUFFER_BYTES)

        try {
            BufferedInputStream(FileInputStream(targetFile), IO_BUFFER_BYTES).use { rawIn ->
                cipher.wrapInputStream(rawIn, aad).use { decIn ->
                    BufferedOutputStream(FileOutputStream(tempFile), IO_BUFFER_BYTES).use { plainOut ->
                        while (true) {
                            val read = decIn.read(buffer)
                            if (read <= 0) break
                            plainOut.write(buffer, 0, read)
                        }
                        plainOut.flush()
                    }
                }
            }

            moveAtomically(tempFile, targetFile)
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }
    }

    private fun collectDayFiles(lifeLogRoot: File): List<Pair<String, File>> {
        val daysDir = File(lifeLogRoot, DAYS_DIR_NAME)
        if (!daysDir.exists() || !daysDir.isDirectory) return emptyList()

        val rootPath = lifeLogRoot.toPath().toAbsolutePath().normalize()
        return daysDir.walkTopDown()
            .filter { file -> file.isFile && !file.name.startsWith('.') }
            .map { file ->
                val relPath = rootPath
                    .relativize(file.toPath().toAbsolutePath().normalize())
                    .toString()
                    .replace('\\', '/')
                relPath to file
            }
            .sortedBy { it.first }
            .toList()
    }

    private fun resolveSafeChild(rootDir: File, relativePath: String): File? {
        val rootPath = rootDir.toPath().toAbsolutePath().normalize()
        val resolved = rootPath.resolve(relativePath).normalize()
        return if (resolved.startsWith(rootPath)) resolved.toFile() else null
    }

    private fun readJournal(journalFile: File): MigrationJournal {
        if (!journalFile.exists() || journalFile.length() == 0L) {
            return MigrationJournal()
        }
        return runCatching {
            val raw = journalFile.readText(StandardCharsets.UTF_8)
            json.decodeFromString<MigrationJournal>(raw)
        }.getOrElse { MigrationJournal() }
    }

    private fun writeJournalAtomically(journalFile: File, journal: MigrationJournal) {
        val parent = journalFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tempFile = File(parent, ".${journalFile.name}.tmp")
        val bytes = json.encodeToString(journal).toByteArray(StandardCharsets.UTF_8)
        try {
            tempFile.outputStream().use { out ->
                out.write(bytes)
                out.flush()
            }
            moveAtomically(tempFile, journalFile)
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }
    }

    private fun moveAtomically(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }
}
