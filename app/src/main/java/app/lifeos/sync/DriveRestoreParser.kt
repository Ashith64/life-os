package app.lifeos.sync

import app.lifeos.core.files.DayFileWriter
import app.lifeos.core.files.DayTasksDocument
import app.lifeos.core.journal.DayJournalDocument
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.sleep.DaySleepDocument
import app.lifeos.security.StorageCipher
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Parsed, schema-validated contents of a single `days/{yyyy-MM-dd}/` directory
 * ready to be upserted into Room during a Drive restore or import.
 */
data class RestoredDayData(
    val localDate: String,
    val events: List<EventEnvelope> = emptyList(),
    val tasks: DayTasksDocument? = null,
    val journal: DayJournalDocument? = null,
    val sleep: DaySleepDocument? = null,
    val rollupJson: String? = null
)

/**
 * Pure Kotlin parser for `LifeLog/days/{yyyy-MM-dd}/` day-mirror files.
 *
 * Invariants:
 * - Every file read passes through [StorageCipher.decrypt] with `relativePath` UTF-8 bytes as AAD.
 * - Rejects any file or event whose `schema_version` is `< 1` or exceeds
 *   [EventEnvelope.CURRENT_SCHEMA_VERSION] with [IllegalArgumentException].
 */
class DriveRestoreParser(
    private val cipher: StorageCipher,
    json: Json = EventEnvelope.DefaultJson
) {

    private val json: Json = Json(json) {
        ignoreUnknownKeys = true
    }

    /**
     * Parses all recognized day files under `[rootDir]/days/[localDate]/`.
     * Missing optional files are returned as `null` (or empty list for events).
     */
    fun parseDayDirectory(
        rootDir: File,
        localDate: String
    ): RestoredDayData {
        require(DATE_REGEX.matches(localDate)) {
            "localDate must match yyyy-MM-dd, was '$localDate'"
        }

        val dayRelativePrefix = "days/$localDate"
        val dayDir = File(rootDir, dayRelativePrefix)
        if (!dayDir.exists() || !dayDir.isDirectory) {
            return RestoredDayData(localDate = localDate)
        }

        // 1. Parse all event JSONL streams.
        val events = mutableListOf<EventEnvelope>()
        for (fileName in DayFileWriter.ALL_EVENT_FILE_NAMES) {
            val file = File(dayDir, fileName)
            if (!file.exists() || !file.isFile) continue

            val relativePath = "$dayRelativePrefix/$fileName"
            val text = decryptToUtf8(file, relativePath)
            val lines = text.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            for (line in lines) {
                val envelope = json.decodeFromString<EventEnvelope>(line)
                validateSchemaVersion(envelope.schemaVersion, relativePath)
                events.add(envelope)
            }
        }

        // 2. Parse structured JSON day documents.
        val tasks = readOptionalFile(dayDir, dayRelativePrefix, DayFileWriter.FILE_TASKS)
            ?.let { (relativePath, content) ->
                val doc = json.decodeFromString<DayTasksDocument>(content)
                validateSchemaVersion(doc.schemaVersion, relativePath)
                doc
            }

        val journal = readOptionalFile(dayDir, dayRelativePrefix, DayFileWriter.FILE_JOURNAL)
            ?.let { (relativePath, content) ->
                val doc = json.decodeFromString<DayJournalDocument>(content)
                validateSchemaVersion(doc.schemaVersion, relativePath)
                doc
            }

        val sleep = readOptionalFile(dayDir, dayRelativePrefix, DayFileWriter.FILE_SLEEP)
            ?.let { (relativePath, content) ->
                val doc = json.decodeFromString<DaySleepDocument>(content)
                validateSchemaVersion(doc.schemaVersion, relativePath)
                doc
            }

        val rollupJson = readOptionalFile(dayDir, dayRelativePrefix, DayFileWriter.FILE_ROLLUP)
            ?.let { (relativePath, content) ->
                val trimmed = content.trim()
                if (trimmed.isEmpty()) {
                    null
                } else {
                    val element = json.parseToJsonElement(trimmed)
                    if (element is JsonObject) {
                        val version = element["schema_version"]?.jsonPrimitive?.intOrNull
                        if (version != null) {
                            validateSchemaVersion(version, relativePath)
                        }
                    }
                    trimmed
                }
            }

        val sortedEvents = events.sortedWith(compareBy<EventEnvelope>({ it.tsUtc }, { it.id }))

        return RestoredDayData(
            localDate = localDate,
            events = sortedEvents,
            tasks = tasks,
            journal = journal,
            sleep = sleep,
            rollupJson = rollupJson
        )
    }

    private fun readOptionalFile(
        dayDir: File,
        dayRelativePrefix: String,
        fileName: String
    ): Pair<String, String>? {
        val file = File(dayDir, fileName)
        if (!file.exists() || !file.isFile) return null
        val relativePath = "$dayRelativePrefix/$fileName"
        return relativePath to decryptToUtf8(file, relativePath)
    }

    private fun decryptToUtf8(file: File, relativePath: String): String {
        val encrypted = file.readBytes()
        val plainBytes = cipher.decrypt(
            cipherBytes = encrypted,
            associatedData = relativePath.toByteArray(StandardCharsets.UTF_8)
        )
        return String(plainBytes, StandardCharsets.UTF_8)
    }

    private fun validateSchemaVersion(schemaVersion: Int, relativePath: String) {
        require(schemaVersion in 1..EventEnvelope.CURRENT_SCHEMA_VERSION) {
            "Unsupported schema_version $schemaVersion in $relativePath " +
                "(supported: 1..${EventEnvelope.CURRENT_SCHEMA_VERSION})"
        }
    }

    companion object {
        private val DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
    }
}
