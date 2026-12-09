package app.lifeos.export

import app.lifeos.core.db.entity.DailyRollupEntity
import app.lifeos.core.db.entity.EventEntity
import app.lifeos.core.db.entity.JournalEntryEntity
import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.toEnvelope
import app.lifeos.core.rollups.DailyRollupMetrics
import kotlinx.coroutines.Job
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
 * Captures the coroutine [Job] once at [export] entry and delegates work to focused, single-session
 * helpers with minimal suspend points so multi-month exports stay bounded in heap memory and
 * generate small, ART-verifier-friendly DEX state machines.
 */
class LifeOsExporter(
    private val json: Json = EventEnvelope.DefaultJson,
    private val pageSize: Int = DEFAULT_PAGE_SIZE
) {

    init {
        require(pageSize > 0) { "pageSize must be positive, was $pageSize" }
    }

    private class ZipExportSession(
        val request: ExportRequest,
        val dataSource: ExportDataSource,
        val includeRawEventsAndMirror: Boolean,
        val appVersion: String,
        val exportedAtMs: Long,
        val startNanos: Long,
        val job: Job?,
        val onProgress: (ExportProgress) -> Unit,
        val bufferedOut: BufferedOutputStream,
        val zipOut: ZipOutputStream,
        val archiveFiles: List<ExportFileSource>
    ) {
        val totalSteps: Int = (if (includeRawEventsAndMirror) 7 else 6) + archiveFiles.size
        var completedSteps: Int = 0
        var totalRowsExported: Long = 0L
        val manifestEntries: MutableList<ExportManifestEntry> = mutableListOf()

        fun checkActive() {
            job?.ensureActive()
        }

        fun reportStage(stage: String) {
            onProgress(ExportProgress(stage = stage, completedSteps = completedSteps, totalSteps = totalSteps))
        }

        fun recordEntry(entry: ExportManifestEntry, rowsWritten: Long = 0L) {
            manifestEntries.add(entry)
            totalRowsExported += rowsWritten
            completedSteps++
        }
    }

    private class JsonlExportSession(
        val request: ExportRequest,
        val output: OutputStream,
        val dataSource: ExportDataSource,
        val appVersion: String,
        val exportedAtMs: Long,
        val startNanos: Long,
        val job: Job?,
        val onProgress: (ExportProgress) -> Unit
    )

    suspend fun export(
        request: ExportRequest,
        output: OutputStream,
        dataSource: ExportDataSource,
        appVersion: String,
        exportedAtMs: Long = System.currentTimeMillis(),
        onProgress: (ExportProgress) -> Unit = {}
    ): ExportResult {
        val startNanos = System.nanoTime()
        val job = currentCoroutineContext()[Job]

        return if (request.format == ExportFormat.JSONL_EVENTS) {
            val session = JsonlExportSession(
                request = request,
                output = output,
                dataSource = dataSource,
                appVersion = appVersion,
                exportedAtMs = exportedAtMs,
                startNanos = startNanos,
                job = job,
                onProgress = onProgress
            )
            exportJsonlEvents(session)
        } else {
            val includeRawAndMirror = request.format == ExportFormat.FULL_ZIP
            val archiveFiles = if (includeRawAndMirror) {
                dataSource.listArchiveFiles(
                    startDate = request.startDate,
                    endDate = request.endDate,
                    includeMedia = request.includeMedia
                )
            } else {
                emptyList()
            }
            val bufferedOut = BufferedOutputStream(output, IO_BUFFER_SIZE)
            val session = ZipExportSession(
                request = request,
                dataSource = dataSource,
                includeRawEventsAndMirror = includeRawAndMirror,
                appVersion = appVersion,
                exportedAtMs = exportedAtMs,
                startNanos = startNanos,
                job = job,
                onProgress = onProgress,
                bufferedOut = bufferedOut,
                zipOut = ZipOutputStream(bufferedOut),
                archiveFiles = archiveFiles
            )
            exportZipArchive(session)
        }
    }

    private suspend fun exportJsonlEvents(session: JsonlExportSession): ExportResult {
        session.onProgress(
            ExportProgress(stage = "Streaming $FILE_EVENTS_JSONL", completedSteps = 0, totalSteps = 1)
        )

        val bufferedOut = BufferedOutputStream(session.output, IO_BUFFER_SIZE)
        val hashingOut = HashingCountingOutputStream(bufferedOut)
        val writer = BufferedWriter(
            OutputStreamWriter(hashingOut, StandardCharsets.UTF_8),
            IO_BUFFER_SIZE
        )

        var rowCount = 0L
        var offset = 0
        while (true) {
            session.job?.ensureActive()
            val page = session.dataSource.getEventsPage(
                session.request.startDate,
                session.request.endDate,
                pageSize,
                offset
            )
            if (page.isEmpty()) break
            for (entity in page) {
                writer.write(json.encodeToString(entity.toEnvelope(json)))
                writer.write('\n'.code)
                rowCount++
            }
            writer.flush()
            if (page.size < pageSize) break
            offset += page.size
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
            appVersion = session.appVersion,
            exportedAtMs = session.exportedAtMs,
            format = session.request.format.name,
            startDate = session.request.startDate,
            endDate = session.request.endDate,
            includeMedia = false,
            files = listOf(entry)
        )

        session.onProgress(ExportProgress(stage = "Export complete", completedSteps = 1, totalSteps = 1))

        return ExportResult(
            format = session.request.format,
            manifest = manifest,
            totalFiles = 1,
            totalBytesWritten = hashingOut.byteCount,
            totalRowsExported = rowCount,
            durationMs = (System.nanoTime() - session.startNanos) / 1_000_000L
        )
    }

    private suspend fun exportZipArchive(session: ZipExportSession): ExportResult {
        writeDataDictionaryEntry(session)
        exportEventsAndRollups(session)
        exportTasksAndSleep(session)
        exportJournalEntriesCsvEntry(session)
        exportArchiveFiles(session)
        return finalizeZipArchive(session)
    }

    private suspend fun exportEventsAndRollups(session: ZipExportSession) {
        if (session.includeRawEventsAndMirror) {
            exportEventsJsonlEntry(session)
        }
        exportDailyRollupsCsvEntry(session)
    }

    private suspend fun exportTasksAndSleep(session: ZipExportSession) {
        exportTasksCsvEntry(session)
        exportSleepNightsCsvEntry(session)
    }

    private fun writeDataDictionaryEntry(session: ZipExportSession) {
        session.checkActive()
        session.reportStage("Writing $FILE_DATA_DICTIONARY")
        val entry = writeStaticUtf8ZipEntry(
            zipOut = session.zipOut,
            entryPath = FILE_DATA_DICTIONARY,
            content = DataDictionaryGenerator.generate()
        )
        session.recordEntry(entry)
    }

    private suspend fun exportEventsJsonlEntry(session: ZipExportSession) {
        session.checkActive()
        session.reportStage("Streaming $FILE_EVENTS_JSONL")
        session.zipOut.putNextEntry(ZipEntry(FILE_EVENTS_JSONL))
        val hashingOut = HashingCountingOutputStream(session.zipOut)
        val writer = BufferedWriter(
            OutputStreamWriter(hashingOut, StandardCharsets.UTF_8),
            IO_BUFFER_SIZE
        )

        var rowCount = 0L
        var offset = 0
        while (true) {
            session.checkActive()
            val page = session.dataSource.getEventsPage(
                session.request.startDate,
                session.request.endDate,
                pageSize,
                offset
            )
            if (page.isEmpty()) break
            for (entity in page) {
                writer.write(json.encodeToString(entity.toEnvelope(json)))
                writer.write('\n'.code)
                rowCount++
            }
            writer.flush()
            if (page.size < pageSize) break
            offset += page.size
        }

        writer.flush()
        hashingOut.flush()
        session.zipOut.closeEntry()

        session.recordEntry(
            entry = ExportManifestEntry(
                path = FILE_EVENTS_JSONL,
                sha256 = hashingOut.sha256Hex(),
                byteSize = hashingOut.byteCount,
                rowCount = rowCount
            ),
            rowsWritten = rowCount
        )
    }

    private suspend fun exportDailyRollupsCsvEntry(session: ZipExportSession) {
        session.checkActive()
        session.reportStage("Writing $FILE_DAILY_ROLLUPS_CSV")
        session.zipOut.putNextEntry(ZipEntry(FILE_DAILY_ROLLUPS_CSV))
        val hashingOut = HashingCountingOutputStream(session.zipOut)
        val writer = BufferedWriter(
            OutputStreamWriter(hashingOut, StandardCharsets.UTF_8),
            IO_BUFFER_SIZE
        )

        CsvWriterHelper.writeRow(writer, ROLLUP_CSV_HEADERS)
        var rowCount = 0L
        var offset = 0
        while (true) {
            session.checkActive()
            val page = session.dataSource.getDailyRollupsPage(
                session.request.startDate,
                session.request.endDate,
                pageSize,
                offset
            )
            if (page.isEmpty()) break
            for (entity in page) {
                val decoded = runCatching {
                    json.decodeFromString<DailyRollupMetrics>(entity.metrics)
                }.getOrNull()
                CsvWriterHelper.writeRow(writer, buildRollupCsvRow(entity, decoded))
                rowCount++
            }
            writer.flush()
            if (page.size < pageSize) break
            offset += page.size
        }

        writer.flush()
        hashingOut.flush()
        session.zipOut.closeEntry()

        session.recordEntry(
            entry = ExportManifestEntry(
                path = FILE_DAILY_ROLLUPS_CSV,
                sha256 = hashingOut.sha256Hex(),
                byteSize = hashingOut.byteCount,
                rowCount = rowCount
            ),
            rowsWritten = rowCount
        )
    }

    private suspend fun exportTasksCsvEntry(session: ZipExportSession) {
        session.checkActive()
        session.reportStage("Writing $FILE_TASKS_CSV")
        session.zipOut.putNextEntry(ZipEntry(FILE_TASKS_CSV))
        val hashingOut = HashingCountingOutputStream(session.zipOut)
        val writer = BufferedWriter(
            OutputStreamWriter(hashingOut, StandardCharsets.UTF_8),
            IO_BUFFER_SIZE
        )

        CsvWriterHelper.writeRow(writer, TASK_CSV_HEADERS)
        var rowCount = 0L
        var offset = 0
        while (true) {
            session.checkActive()
            val page = session.dataSource.getTaskInstancesPage(
                session.request.startDate,
                session.request.endDate,
                pageSize,
                offset
            )
            if (page.isEmpty()) break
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
                rowCount++
            }
            writer.flush()
            if (page.size < pageSize) break
            offset += page.size
        }

        writer.flush()
        hashingOut.flush()
        session.zipOut.closeEntry()

        session.recordEntry(
            entry = ExportManifestEntry(
                path = FILE_TASKS_CSV,
                sha256 = hashingOut.sha256Hex(),
                byteSize = hashingOut.byteCount,
                rowCount = rowCount
            ),
            rowsWritten = rowCount
        )
    }

    private suspend fun exportSleepNightsCsvEntry(session: ZipExportSession) {
        session.checkActive()
        session.reportStage("Writing $FILE_SLEEP_NIGHTS_CSV")
        session.zipOut.putNextEntry(ZipEntry(FILE_SLEEP_NIGHTS_CSV))
        val hashingOut = HashingCountingOutputStream(session.zipOut)
        val writer = BufferedWriter(
            OutputStreamWriter(hashingOut, StandardCharsets.UTF_8),
            IO_BUFFER_SIZE
        )

        CsvWriterHelper.writeRow(writer, SLEEP_CSV_HEADERS)
        var rowCount = 0L
        var offset = 0
        while (true) {
            session.checkActive()
            val page = session.dataSource.getSleepNightsPage(
                session.request.startDate,
                session.request.endDate,
                pageSize,
                offset
            )
            if (page.isEmpty()) break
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
                rowCount++
            }
            writer.flush()
            if (page.size < pageSize) break
            offset += page.size
        }

        writer.flush()
        hashingOut.flush()
        session.zipOut.closeEntry()

        session.recordEntry(
            entry = ExportManifestEntry(
                path = FILE_SLEEP_NIGHTS_CSV,
                sha256 = hashingOut.sha256Hex(),
                byteSize = hashingOut.byteCount,
                rowCount = rowCount
            ),
            rowsWritten = rowCount
        )
    }

    private suspend fun exportJournalEntriesCsvEntry(session: ZipExportSession) {
        session.checkActive()
        session.reportStage("Writing $FILE_JOURNAL_ENTRIES_CSV")
        session.zipOut.putNextEntry(ZipEntry(FILE_JOURNAL_ENTRIES_CSV))
        val hashingOut = HashingCountingOutputStream(session.zipOut)
        val writer = BufferedWriter(
            OutputStreamWriter(hashingOut, StandardCharsets.UTF_8),
            IO_BUFFER_SIZE
        )

        CsvWriterHelper.writeRow(writer, JOURNAL_CSV_HEADERS)
        var rowCount = 0L
        var offset = 0
        while (true) {
            session.checkActive()
            val page = session.dataSource.getJournalEntriesPage(
                session.request.startDate,
                session.request.endDate,
                pageSize,
                offset
            )
            if (page.isEmpty()) break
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
                rowCount++
            }
            writer.flush()
            if (page.size < pageSize) break
            offset += page.size
        }

        writer.flush()
        hashingOut.flush()
        session.zipOut.closeEntry()

        session.recordEntry(
            entry = ExportManifestEntry(
                path = FILE_JOURNAL_ENTRIES_CSV,
                sha256 = hashingOut.sha256Hex(),
                byteSize = hashingOut.byteCount,
                rowCount = rowCount
            ),
            rowsWritten = rowCount
        )
    }

    private fun exportArchiveFiles(session: ZipExportSession) {
        if (!session.includeRawEventsAndMirror || session.archiveFiles.isEmpty()) return
        val copyBuffer = ByteArray(IO_BUFFER_SIZE)
        for (fileSource in session.archiveFiles) {
            session.checkActive()
            val sanitizedPath = sanitizeArchivePath(fileSource.archivePath)
            session.reportStage("Copying $sanitizedPath")
            val entry = writeBinaryStreamZipEntry(
                zipOut = session.zipOut,
                entryPath = sanitizedPath,
                openStream = fileSource.openDecryptedStream,
                copyBuffer = copyBuffer,
                job = session.job
            )
            session.recordEntry(entry)
        }
    }

    private fun finalizeZipArchive(session: ZipExportSession): ExportResult {
        session.checkActive()
        session.reportStage("Writing $FILE_MANIFEST_JSON")
        val manifest = ExportManifest(
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = session.appVersion,
            exportedAtMs = session.exportedAtMs,
            format = session.request.format.name,
            startDate = session.request.startDate,
            endDate = session.request.endDate,
            includeMedia = session.includeRawEventsAndMirror && session.request.includeMedia,
            files = session.manifestEntries.toList()
        )
        val manifestEntry = writeStaticUtf8ZipEntry(
            zipOut = session.zipOut,
            entryPath = FILE_MANIFEST_JSON,
            content = json.encodeToString(manifest)
        )
        session.completedSteps++

        session.zipOut.finish()
        session.zipOut.flush()
        session.bufferedOut.flush()
        session.onProgress(
            ExportProgress(
                stage = "Export complete",
                completedSteps = session.totalSteps,
                totalSteps = session.totalSteps
            )
        )

        val totalBytes = session.manifestEntries.sumOf { it.byteSize } + manifestEntry.byteSize
        return ExportResult(
            format = session.request.format,
            manifest = manifest,
            totalFiles = session.manifestEntries.size + 1,
            totalBytesWritten = totalBytes,
            totalRowsExported = session.totalRowsExported,
            durationMs = (System.nanoTime() - session.startNanos) / 1_000_000L
        )
    }

    private fun writeStaticUtf8ZipEntry(
        zipOut: ZipOutputStream,
        entryPath: String,
        content: String
    ): ExportManifestEntry {
        zipOut.putNextEntry(ZipEntry(entryPath))
        val hashingOut = HashingCountingOutputStream(zipOut)
        val writer = BufferedWriter(
            OutputStreamWriter(hashingOut, StandardCharsets.UTF_8),
            IO_BUFFER_SIZE
        )
        writer.write(content)
        writer.flush()
        hashingOut.flush()
        zipOut.closeEntry()

        return ExportManifestEntry(
            path = entryPath,
            sha256 = hashingOut.sha256Hex(),
            byteSize = hashingOut.byteCount,
            rowCount = null
        )
    }

    private fun writeBinaryStreamZipEntry(
        zipOut: ZipOutputStream,
        entryPath: String,
        openStream: () -> InputStream,
        copyBuffer: ByteArray,
        job: Job?
    ): ExportManifestEntry {
        zipOut.putNextEntry(ZipEntry(entryPath))
        val hashingOut = HashingCountingOutputStream(zipOut)
        openStream().use { input ->
            while (true) {
                job?.ensureActive()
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
                entity.localDate
            ) + List(ROLLUP_CSV_HEADERS.size - 3) { null }
        }
        val topAppsJson = json.encodeToString(decoded.topApps)
        val topDomainsJson = json.encodeToString(decoded.topDomains)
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
            decoded.sleepVerified?.toString(),
            decoded.webVisitCount.toString(),
            decoded.webUnavailableCount.toString(),
            topDomainsJson,
            decoded.notificationCount.toString(),
            decoded.stepCount.toString()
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
            "sleep_verified",
            "web_visit_count",
            "web_unavailable_count",
            "top_domains_json",
            "notification_count",
            "step_count"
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
