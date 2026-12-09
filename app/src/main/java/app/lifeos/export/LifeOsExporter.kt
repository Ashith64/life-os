package app.lifeos.export

import app.lifeos.core.db.entity.DailyRollupEntity
import app.lifeos.core.db.entity.EventEntity
import app.lifeos.core.db.entity.JournalEntryEntity
import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.toEnvelope
import app.lifeos.core.rollups.DailyRollupMetrics
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.BufferedWriter
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Descriptor for a single decrypted `LifeLog/` or `media/` file streamed into a `FULL_ZIP` export.
 *
 * @property archivePath Relative path inside the ZIP archive (e.g., `LifeLog/days/2026-12-09/tasks.json`
 *   or `media/2026-12-09/photo_091010.webp`).
 * @property relativeEncryptedPath Canonical relative path under `LifeLog/` used as cipher AAD.
 * @property openDecryptedStream Opens a fresh plaintext [InputStream] (caller closes it after streaming).
 */
data class ExportFileSource(
    val archivePath: String,
    val relativeEncryptedPath: String,
    val openDecryptedStream: () -> InputStream
)

/**
 * Pure Kotlin paged data source abstraction allowing [LifeOsExporter] to stream multi-month
 * exports in bounded memory chunks and remain unit-testable without Room or Android Context.
 */
interface ExportDataSource {

    suspend fun getEventsPage(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<EventEntity>

    suspend fun getDailyRollupsPage(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<DailyRollupEntity>

    suspend fun getTaskInstancesPage(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<TaskInstanceEntity>

    suspend fun getSleepNightsPage(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<SleepNightEntity>

    suspend fun getJournalEntriesPage(
        startDate: String?,
        endDate: String?,
        limit: Int,
        offset: Int
    ): List<JournalEntryEntity>

    fun listArchiveFiles(
        startDate: String?,
        endDate: String?,
        includeMedia: Boolean
    ): List<ExportFileSource>
}

/**
 * Pure Kotlin streaming exporter supporting [ExportFormat.FULL_ZIP], [ExportFormat.JSONL_EVENTS],
 * and [ExportFormat.CSV_BUNDLE].
 *
 * All entries are streamed directly through a [HashingCountingOutputStream] using fixed-size
 * buffers and paged reads so multi-month exports never hold full tables or media files in RAM.
 */
class LifeOsExporter(
    private val json: Json = EventEnvelope.DefaultJson,
    private val pageSize: Int = DEFAULT_PAGE_SIZE
) {

    init {
        require(pageSize > 0) { "pageSize must be positive, was $pageSize" }
    }

    suspend fun export(
        request: ExportRequest,
        output: OutputStream,
        dataSource: ExportDataSource,
        appVersion: String,
        exportedAtMs: Long = System.currentTimeMillis(),
        onProgress: (ExportProgress) -> Unit = {}
    ): ExportResult {
        val startNanos = System.nanoTime()
        return when (request.format) {
            ExportFormat.JSONL_EVENTS -> exportJsonlEvents(
                request = request,
                output = output,
                dataSource = dataSource,
                appVersion = appVersion,
                exportedAtMs = exportedAtMs,
                startNanos = startNanos,
                onProgress = onProgress
            )

            ExportFormat.CSV_BUNDLE -> exportZipArchive(
                request = request,
                output = output,
                dataSource = dataSource,
                includeRawEventsAndMirror = false,
                appVersion = appVersion,
                exportedAtMs = exportedAtMs,
                startNanos = startNanos,
                onProgress = onProgress
            )

            ExportFormat.FULL_ZIP -> exportZipArchive(
                request = request,
                output = output,
                dataSource = dataSource,
                includeRawEventsAndMirror = true,
                appVersion = appVersion,
                exportedAtMs = exportedAtMs,
                startNanos = startNanos,
                onProgress = onProgress
            )
        }
    }

    private suspend fun exportJsonlEvents(
        request: ExportRequest,
        output: OutputStream,
        dataSource: ExportDataSource,
        appVersion: String,
        exportedAtMs: Long,
        startNanos: Long,
        onProgress: (ExportProgress) -> Unit
    ): ExportResult {
        onProgress(ExportProgress(stage = "Streaming $FILE_EVENTS_JSONL", completedSteps = 0, totalSteps = 1))

        val bufferedOut = BufferedOutputStream(output, IO_BUFFER_SIZE)
        val hashingOut = HashingCountingOutputStream(bufferedOut)
        val writer = BufferedWriter(
            OutputStreamWriter(hashingOut, StandardCharsets.UTF_8),
            IO_BUFFER_SIZE
        )

        var rowCount = 0L
        streamPages(
            fetchPage = { limit, offset ->
                dataSource.getEventsPage(request.startDate, request.endDate, limit, offset)
            }
        ) { page ->
            for (entity in page) {
                writer.write(json.encodeToString(entity.toEnvelope(json)))
                writer.write('\n'.code)
                rowCount++
            }
            writer.flush()
        }

        writer.flush()
        hashingOut.flush()
        bufferedOut.flush()

        val entry = ExportManifestEntry(
            path = FILE_EVENTS_JSONL,
            sha256 = hashingOut.sha256Hex(),
            byteSize = hashingOut.byteCount,
            rowCount = rowCount
        )
        val manifest = ExportManifest(
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = appVersion,
            exportedAtMs = exportedAtMs,
            format = request.format.name,
            startDate = request.startDate,
            endDate = request.endDate,
            includeMedia = false,
            files = listOf(entry)
        )

        onProgress(ExportProgress(stage = "Export complete", completedSteps = 1, totalSteps = 1))

        return ExportResult(
            format = request.format,
            manifest = manifest,
            totalFiles = 1,
            totalBytesWritten = hashingOut.byteCount,
            totalRowsExported = rowCount,
            durationMs = (System.nanoTime() - startNanos) / 1_000_000L
        )
    }

    private suspend fun exportZipArchive(
        request: ExportRequest,
        output: OutputStream,
        dataSource: ExportDataSource,
        includeRawEventsAndMirror: Boolean,
        appVersion: String,
        exportedAtMs: Long,
        startNanos: Long,
        onProgress: (ExportProgress) -> Unit
    ): ExportResult {
        val archiveFiles = if (includeRawEventsAndMirror) {
            dataSource.listArchiveFiles(
                startDate = request.startDate,
                endDate = request.endDate,
                includeMedia = request.includeMedia
            )
        } else {
            emptyList()
        }

        val coreSteps = if (includeRawEventsAndMirror) 7 else 6
        val totalSteps = coreSteps + archiveFiles.size
        var completedSteps = 0

        val manifestEntries = mutableListOf<ExportManifestEntry>()
        var totalRowsExported = 0L

        val bufferedOut = BufferedOutputStream(output, IO_BUFFER_SIZE)
        val zipOut = ZipOutputStream(bufferedOut)

        // 1. data_dictionary.md
        currentCoroutineContext().ensureActive()
        onProgress(ExportProgress("Writing $FILE_DATA_DICTIONARY", completedSteps, totalSteps))
        manifestEntries.add(
            writeUtf8ZipEntry(zipOut, FILE_DATA_DICTIONARY) { writer ->
                writer.write(DataDictionaryGenerator.generate())
            }
        )
        completedSteps++

        // 2. events.jsonl (FULL_ZIP only)
        if (includeRawEventsAndMirror) {
            currentCoroutineContext().ensureActive()
            onProgress(ExportProgress("Streaming $FILE_EVENTS_JSONL", completedSteps, totalSteps))
            var eventRows = 0L
            manifestEntries.add(
                writeUtf8ZipEntry(zipOut, FILE_EVENTS_JSONL, rowCountProvider = { eventRows }) { writer ->
                    streamPages(
                        fetchPage = { limit, offset ->
                            dataSource.getEventsPage(request.startDate, request.endDate, limit, offset)
                        }
                    ) { page ->
                        for (entity in page) {
                            writer.write(json.encodeToString(entity.toEnvelope(json)))
                            writer.write('\n'.code)
                            eventRows++
                        }
                        writer.flush()
                    }
                }
            )
            totalRowsExported += eventRows
            completedSteps++
        }

        // 3. csv/daily_rollups.csv
        currentCoroutineContext().ensureActive()
        onProgress(ExportProgress("Writing $FILE_DAILY_ROLLUPS_CSV", completedSteps, totalSteps))
        var rollupRows = 0L
        manifestEntries.add(
            writeUtf8ZipEntry(zipOut, FILE_DAILY_ROLLUPS_CSV, rowCountProvider = { rollupRows }) { writer ->
                CsvWriterHelper.writeRow(writer, ROLLUP_CSV_HEADERS)
                streamPages(
                    fetchPage = { limit, offset ->
                        dataSource.getDailyRollupsPage(request.startDate, request.endDate, limit, offset)
                    }
                ) { page ->
                    for (entity in page) {
                        val decoded = runCatching {
                            json.decodeFromString<DailyRollupMetrics>(entity.metrics)
                        }.getOrNull()
                        CsvWriterHelper.writeRow(writer, buildRollupCsvRow(entity, decoded))
                        rollupRows++
                    }
                    writer.flush()
                }
            }
        )
        totalRowsExported += rollupRows
        completedSteps++

        // 4. csv/tasks.csv
        currentCoroutineContext().ensureActive()
        onProgress(ExportProgress("Writing $FILE_TASKS_CSV", completedSteps, totalSteps))
        var taskRows = 0L
        manifestEntries.add(
            writeUtf8ZipEntry(zipOut, FILE_TASKS_CSV, rowCountProvider = { taskRows }) { writer ->
                CsvWriterHelper.writeRow(writer, TASK_CSV_HEADERS)
                streamPages(
                    fetchPage = { limit, offset ->
                        dataSource.getTaskInstancesPage(request.startDate, request.endDate, limit, offset)
                    }
                ) { page ->
                    for (task in page) {
                        CsvWriterHelper.writeRow(
                            writer,
                            listOf(
                                EventEnvelope.CURRENT_SCHEMA_VERSION.toString(),
                                task.id.toString(),
                                task.date,
                                task.templateId?.toString(),
                                task.title,
                                task.status,
                                task.completedTs?.toString(),
                                task.originDate,
                                task.daysOverdue.toString(),
                                task.carryOver.toString(),
                                task.isExtra.toString()
                            )
                        )
                        taskRows++
                    }
                    writer.flush()
                }
            }
        )
        totalRowsExported += taskRows
        completedSteps++

        // 5. csv/sleep_nights.csv
        currentCoroutineContext().ensureActive()
        onProgress(ExportProgress("Writing $FILE_SLEEP_NIGHTS_CSV", completedSteps, totalSteps))
        var sleepRows = 0L
        manifestEntries.add(
            writeUtf8ZipEntry(zipOut, FILE_SLEEP_NIGHTS_CSV, rowCountProvider = { sleepRows }) { writer ->
                CsvWriterHelper.writeRow(writer, SLEEP_CSV_HEADERS)
                streamPages(
                    fetchPage = { limit, offset ->
                        dataSource.getSleepNightsPage(request.startDate, request.endDate, limit, offset)
                    }
                ) { page ->
                    for (night in page) {
                        val durationMs = (night.wakeTs - night.bedTs).coerceAtLeast(0L)
                        CsvWriterHelper.writeRow(
                            writer,
                            listOf(
                                EventEnvelope.CURRENT_SCHEMA_VERSION.toString(),
                                night.id.toString(),
                                night.nightDate,
                                night.bedTs.toString(),
                                night.wakeTs.toString(),
                                durationMs.toString(),
                                night.source,
                                night.confidence.toString(),
                                night.verified.toString(),
                                night.awakenings.toString(),
                                night.nap.toString(),
                                night.engineVersion.toString()
                            )
                        )
                        sleepRows++
                    }
                    writer.flush()
                }
            }
        )
        totalRowsExported += sleepRows
        completedSteps++

        // 6. csv/journal_entries.csv
        currentCoroutineContext().ensureActive()
        onProgress(ExportProgress("Writing $FILE_JOURNAL_ENTRIES_CSV", completedSteps, totalSteps))
        var journalRows = 0L
        manifestEntries.add(
            writeUtf8ZipEntry(zipOut, FILE_JOURNAL_ENTRIES_CSV, rowCountProvider = { journalRows }) { writer ->
                CsvWriterHelper.writeRow(writer, JOURNAL_CSV_HEADERS)
                streamPages(
                    fetchPage = { limit, offset ->
                        dataSource.getJournalEntriesPage(request.startDate, request.endDate, limit, offset)
                    }
                ) { page ->
                    for (entry in page) {
                        CsvWriterHelper.writeRow(
                            writer,
                            listOf(
                                EventEnvelope.CURRENT_SCHEMA_VERSION.toString(),
                                entry.id.toString(),
                                entry.localDate,
                                entry.answers,
                                entry.freeText,
                                entry.mood?.toString()
                            )
                        )
                        journalRows++
                    }
                    writer.flush()
                }
            }
        )
        totalRowsExported += journalRows
        completedSteps++

        // 7. Decrypted LifeLog/... and optional media/... files
        if (includeRawEventsAndMirror && archiveFiles.isNotEmpty()) {
            val copyBuffer = ByteArray(IO_BUFFER_SIZE)
            for (fileSource in archiveFiles) {
                currentCoroutineContext().ensureActive()
                val sanitizedPath = sanitizeArchivePath(fileSource.archivePath)
                onProgress(ExportProgress("Copying $sanitizedPath", completedSteps, totalSteps))
                manifestEntries.add(
                    writeBinaryStreamZipEntry(
                        zipOut = zipOut,
                        entryPath = sanitizedPath,
                        openStream = fileSource.openDecryptedStream,
                        copyBuffer = copyBuffer
                    )
                )
                completedSteps++
            }
        }

        // 8. Final manifest.json carrying SHA-256, byte_size, and row_count for all preceding entries
        currentCoroutineContext().ensureActive()
        onProgress(ExportProgress("Writing $FILE_MANIFEST_JSON", completedSteps, totalSteps))
        val manifest = ExportManifest(
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = appVersion,
            exportedAtMs = exportedAtMs,
            format = request.format.name,
            startDate = request.startDate,
            endDate = request.endDate,
            includeMedia = includeRawEventsAndMirror && request.includeMedia,
            files = manifestEntries.toList()
        )
        val manifestEntry = writeUtf8ZipEntry(zipOut, FILE_MANIFEST_JSON) { writer ->
            writer.write(json.encodeToString(manifest))
        }
        completedSteps++

        zipOut.finish()
        zipOut.flush()
        bufferedOut.flush()
        onProgress(ExportProgress("Export complete", totalSteps, totalSteps))

        val totalBytes = manifestEntries.sumOf { it.byteSize } + manifestEntry.byteSize
        return ExportResult(
            format = request.format,
            manifest = manifest,
            totalFiles = manifestEntries.size + 1,
            totalBytesWritten = totalBytes,
            totalRowsExported = totalRowsExported,
            durationMs = (System.nanoTime() - startNanos) / 1_000_000L
        )
    }

    private suspend fun <T> streamPages(
        fetchPage: suspend (limit: Int, offset: Int) -> List<T>,
        onPage: suspend (List<T>) -> Unit
    ) {
        var offset = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val page = fetchPage(pageSize, offset)
            if (page.isEmpty()) break
            onPage(page)
            if (page.size < pageSize) break
            offset += page.size
        }
    }

    private suspend fun writeUtf8ZipEntry(
        zipOut: ZipOutputStream,
        entryPath: String,
        rowCountProvider: (() -> Long)? = null,
        block: suspend (BufferedWriter) -> Unit
    ): ExportManifestEntry {
        zipOut.putNextEntry(ZipEntry(entryPath))
        val hashingOut = HashingCountingOutputStream(zipOut)
        val writer = BufferedWriter(
            OutputStreamWriter(hashingOut, StandardCharsets.UTF_8),
            IO_BUFFER_SIZE
        )
        block(writer)
        writer.flush()
        hashingOut.flush()
        zipOut.closeEntry()

        return ExportManifestEntry(
            path = entryPath,
            sha256 = hashingOut.sha256Hex(),
            byteSize = hashingOut.byteCount,
            rowCount = rowCountProvider?.invoke()
        )
    }

    private suspend fun writeBinaryStreamZipEntry(
        zipOut: ZipOutputStream,
        entryPath: String,
        openStream: () -> InputStream,
        copyBuffer: ByteArray
    ): ExportManifestEntry {
        zipOut.putNextEntry(ZipEntry(entryPath))
        val hashingOut = HashingCountingOutputStream(zipOut)
        openStream().use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val bytesRead = input.read(copyBuffer)
                if (bytesRead <= 0) break
                hashingOut.write(copyBuffer, 0, bytesRead)
            }
        }
        hashingOut.flush()
        zipOut.closeEntry()

        return ExportManifestEntry(
            path = entryPath,
            sha256 = hashingOut.sha256Hex(),
            byteSize = hashingOut.byteCount,
            rowCount = null
        )
    }

    private fun buildRollupCsvRow(
        entity: DailyRollupEntity,
        decoded: DailyRollupMetrics?
    ): List<String?> {
        if (decoded == null) {
            return listOf(
                EventEnvelope.CURRENT_SCHEMA_VERSION.toString(),
                entity.rollupVersion.toString(),
                entity.localDate,
                null, null, null, null, null, null,
                null, null, null, null, null,
                null, null, null, null, null,
                null, null, null
            )
        }
        val topAppsJson = json.encodeToString(decoded.topApps)
        return listOf(
            decoded.schemaVersion.toString(),
            decoded.rollupVersion.toString(),
            decoded.localDate,
            decoded.computedAtUtc.toString(),
            decoded.totalScreenOnMs.toString(),
            decoded.totalAppForegroundMs.toString(),
            decoded.unlockCount.toString(),
            decoded.screenOnCount.toString(),
            topAppsJson,
            decoded.tasksDone.toString(),
            decoded.tasksDoneLate.toString(),
            decoded.tasksMissed.toString(),
            decoded.tasksOpen.toString(),
            decoded.checkInCount.toString(),
            decoded.avgMood?.toString(),
            decoded.avgEnergy?.toString(),
            decoded.avgStress?.toString(),
            decoded.sleepBedTs?.toString(),
            decoded.sleepWakeTs?.toString(),
            decoded.sleepDurationMs?.toString(),
            decoded.sleepConfidence?.toString(),
            decoded.sleepVerified?.toString()
        )
    }

    private fun sanitizeArchivePath(rawPath: String): String {
        val normalized = rawPath.replace('\\', '/').trimStart('/')
        require(normalized.isNotBlank() && !normalized.split('/').any { it == ".." }) {
            "Invalid archive entry path: '$rawPath'"
        }
        return normalized
    }

    /**
     * Streaming pass-through [OutputStream] that tracks exact uncompressed byte count and computes
     * a SHA-256 digest on the fly without buffering entry payloads or closing [delegate].
     */
    internal class HashingCountingOutputStream(
        private val delegate: OutputStream
    ) : OutputStream() {
        private val digest: MessageDigest = MessageDigest.getInstance("SHA-256")
        var byteCount: Long = 0L
            private set

        override fun write(b: Int) {
            delegate.write(b)
            digest.update(b.toByte())
            byteCount++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (len <= 0) return
            delegate.write(b, off, len)
            digest.update(b, off, len)
            byteCount += len.toLong()
        }

        override fun flush() {
            delegate.flush()
        }

        fun sha256Hex(): String {
            val hashBytes = digest.digest()
            val hex = StringBuilder(hashBytes.size * 2)
            for (b in hashBytes) {
                val value = b.toInt() and 0xFF
                hex.append(HEX_CHARS[value ushr 4])
                hex.append(HEX_CHARS[value and 0x0F])
            }
            return hex.toString()
        }
    }

    companion object {
        const val DEFAULT_PAGE_SIZE = 500
        private const val IO_BUFFER_SIZE = 8 * 1024

        const val FILE_MANIFEST_JSON = "manifest.json"
        const val FILE_DATA_DICTIONARY = "data_dictionary.md"
        const val FILE_EVENTS_JSONL = "events.jsonl"
        const val FILE_DAILY_ROLLUPS_CSV = "csv/daily_rollups.csv"
        const val FILE_TASKS_CSV = "csv/tasks.csv"
        const val FILE_SLEEP_NIGHTS_CSV = "csv/sleep_nights.csv"
        const val FILE_JOURNAL_ENTRIES_CSV = "csv/journal_entries.csv"
        const val LIFELOG_DIR_PREFIX = "LifeLog"

        private val HEX_CHARS = "0123456789abcdef".toCharArray()

        val ROLLUP_CSV_HEADERS: List<String> = listOf(
            "schema_version",
            "rollup_version",
            "local_date",
            "computed_at_utc",
            "total_screen_on_ms",
            "total_app_foreground_ms",
            "unlock_count",
            "screen_on_count",
            "top_apps_json",
            "tasks_done",
            "tasks_done_late",
            "tasks_missed",
            "tasks_open",
            "checkin_count",
            "avg_mood",
            "avg_energy",
            "avg_stress",
            "sleep_bed_ts",
            "sleep_wake_ts",
            "sleep_duration_ms",
            "sleep_confidence",
            "sleep_verified"
        )

        val TASK_CSV_HEADERS: List<String> = listOf(
            "schema_version",
            "id",
            "date",
            "template_id",
            "title",
            "status",
            "completed_ts",
            "origin_date",
            "days_overdue",
            "carry_over",
            "is_extra"
        )

        val SLEEP_CSV_HEADERS: List<String> = listOf(
            "schema_version",
            "id",
            "night_date",
            "bed_ts",
            "wake_ts",
            "duration_ms",
            "source",
            "confidence",
            "verified",
            "awakenings",
            "nap",
            "engine_version"
        )

        val JOURNAL_CSV_HEADERS: List<String> = listOf(
            "schema_version",
            "id",
            "local_date",
            "answers_json",
            "free_text",
            "mood"
        )
    }
}
