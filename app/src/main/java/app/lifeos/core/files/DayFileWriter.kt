package app.lifeos.core.files

import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.security.StorageCipher
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

data class DaySnapshot(
    val localDate: String,
    val events: List<EventEnvelope> = emptyList(),
    val tasksJson: String? = null,
    val journalJson: String? = null,
    val sleepJson: String? = null,
    val rollupJson: String? = null
)

data class WrittenDayFile(
    val relativePath: String,
    val file: File,
    val sha256: String,
    val sizeBytes: Long
)

class DayFileWriter(
    private val rootDir: File,
    private val cipher: StorageCipher,
    private val json: Json = EventEnvelope.DefaultJson
) {

    /**
     * Regenerates all day files for [snapshot.localDate] idempotently under `days/{yyyy-MM-dd}/`.
     * Every write passes through [StorageCipher] and is committed atomically via a temp file.
     */
    fun writeDay(snapshot: DaySnapshot): List<WrittenDayFile> {
        require(DATE_REGEX.matches(snapshot.localDate)) {
            "localDate must match yyyy-MM-dd, was '${snapshot.localDate}'"
        }

        val dayRelativePrefix = "days/${snapshot.localDate}"
        val dayDir = File(rootDir, dayRelativePrefix)
        if (!dayDir.exists()) {
            dayDir.mkdirs()
        }

        val written = mutableListOf<WrittenDayFile>()

        // 1. Group events by target JSONL file and sort deterministically by (tsUtc, id).
        val groupedEvents = snapshot.events.groupBy { eventFileNameForStream(it.stream) }
        for (fileName in ALL_EVENT_FILE_NAMES) {
            val fileEvents = groupedEvents[fileName].orEmpty()
                .sortedWith(compareBy<EventEnvelope>({ it.tsUtc }, { it.id }))
            val relativePath = "$dayRelativePrefix/$fileName"

            if (fileEvents.isEmpty()) {
                deleteIfExists(File(dayDir, fileName))
            } else {
                val content = buildString {
                    for (event in fileEvents) {
                        append(json.encodeToString(event))
                        append('\n')
                    }
                }
                written.add(
                    writeEncryptedAtomically(
                        targetFile = File(dayDir, fileName),
                        relativePath = relativePath,
                        plainBytes = content.toByteArray(StandardCharsets.UTF_8)
                    )
                )
            }
        }

        // 2. Write structured day JSON files when present; remove stale files if null.
        val structuredFiles = listOf(
            FILE_TASKS to snapshot.tasksJson,
            FILE_JOURNAL to snapshot.journalJson,
            FILE_SLEEP to snapshot.sleepJson,
            FILE_ROLLUP to snapshot.rollupJson
        )
        for ((fileName, jsonContent) in structuredFiles) {
            val relativePath = "$dayRelativePrefix/$fileName"
            val targetFile = File(dayDir, fileName)
            if (jsonContent == null) {
                deleteIfExists(targetFile)
            } else {
                written.add(
                    writeEncryptedAtomically(
                        targetFile = targetFile,
                        relativePath = relativePath,
                        plainBytes = jsonContent.toByteArray(StandardCharsets.UTF_8)
                    )
                )
            }
        }

        return written.sortedBy { it.relativePath }
    }

    fun readFile(relativePath: String): ByteArray {
        val file = File(rootDir, relativePath)
        val encrypted = file.readBytes()
        return cipher.decrypt(encrypted, associatedData = relativePath.toByteArray(StandardCharsets.UTF_8))
    }

    private fun writeEncryptedAtomically(
        targetFile: File,
        relativePath: String,
        plainBytes: ByteArray
    ): WrittenDayFile {
        val aad = relativePath.toByteArray(StandardCharsets.UTF_8)
        val encryptedBytes = cipher.encrypt(plainBytes, associatedData = aad)
        val hash = sha256Hex(encryptedBytes)

        val tempFile = File(targetFile.parentFile, ".${targetFile.name}.tmp")
        try {
            tempFile.outputStream().use { out ->
                out.write(encryptedBytes)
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

        return WrittenDayFile(
            relativePath = relativePath,
            file = targetFile,
            sha256 = hash,
            sizeBytes = encryptedBytes.size.toLong()
        )
    }

    private fun deleteIfExists(file: File) {
        if (file.exists()) {
            file.delete()
        }
    }

    companion object {
        const val FILE_EVENTS_SCREEN = "events_screen.jsonl"
        const val FILE_EVENTS_APP_SESSION = "events_app_session.jsonl"
        const val FILE_EVENTS_WEB = "events_web.jsonl"
        const val FILE_EVENTS_SLEEP_API = "events_sleep_api.jsonl"
        const val FILE_EVENTS_CHECKIN = "events_checkin.jsonl"
        const val FILE_EVENTS_MISC = "events_misc.jsonl"

        const val FILE_TASKS = "tasks.json"
        const val FILE_JOURNAL = "journal.json"
        const val FILE_SLEEP = "sleep.json"
        const val FILE_ROLLUP = "rollup.json"

        val ALL_EVENT_FILE_NAMES: List<String> = listOf(
            FILE_EVENTS_SCREEN,
            FILE_EVENTS_APP_SESSION,
            FILE_EVENTS_WEB,
            FILE_EVENTS_SLEEP_API,
            FILE_EVENTS_CHECKIN,
            FILE_EVENTS_MISC
        )

        private val DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

        fun eventFileNameForStream(stream: String): String = when (stream) {
            EventStreams.SCREEN -> FILE_EVENTS_SCREEN
            EventStreams.APP_SESSION -> FILE_EVENTS_APP_SESSION
            EventStreams.WEB -> FILE_EVENTS_WEB
            EventStreams.SLEEP_API -> FILE_EVENTS_SLEEP_API
            EventStreams.CHECKIN -> FILE_EVENTS_CHECKIN
            else -> FILE_EVENTS_MISC
        }

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val hex = StringBuilder(digest.size * 2)
            for (b in digest) {
                val value = b.toInt() and 0xFF
                hex.append(HEX_CHARS[value ushr 4])
                hex.append(HEX_CHARS[value and 0x0F])
            }
            return hex.toString()
        }

        private val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
