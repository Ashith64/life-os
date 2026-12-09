package app.lifeos.export

import app.lifeos.core.db.entity.DailyRollupEntity
import app.lifeos.core.db.entity.EventEntity
import app.lifeos.core.db.entity.JournalEntryEntity
import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.rollups.AppUsageSummary
import app.lifeos.core.rollups.DailyRollupMetrics
import app.lifeos.core.rollups.DomainVisitSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Persistence target abstraction allowing [LifeOsImporter] to run as pure Kotlin/JVM logic
 * in unit tests without requiring Room or Android Context.
 */
interface ImportTarget {
    suspend fun clearAllForReplace()
    suspend fun insertEvents(events: List<EventEntity>)
    suspend fun upsertRollups(rollups: List<DailyRollupEntity>)
    suspend fun upsertTaskInstances(tasks: List<TaskInstanceEntity>)
    suspend fun upsertSleepNights(nights: List<SleepNightEntity>)
    suspend fun upsertJournalEntries(entries: List<JournalEntryEntity>)
    suspend fun writeEncryptedMirrorOrMedia(relativeEncryptedPath: String, input: InputStream)
}

/**
 * Two-pass streaming importer for Life OS ZIP archives produced by [LifeOsExporter].
 *
 * - **Pass 1 (Strict Integrity Verification):** Non-suspending streaming scan that hashes every
 *   entry on the fly, verifies `manifest.json` and `schema_version`, and aborts before mutating
 *   [ImportTarget] if any entry is missing, corrupted, or uses an unsafe path.
 * - **Pass 2 (Bounded-Memory Streaming Import):** Captures [Job] once at [importZip] entry and
 *   delegates to tiny, shallow `suspend` helpers so ART DEX verification remains clean.
 */
class LifeOsImporter(
    private val json: Json = EventEnvelope.DefaultJson,
    private val batchSize: Int = DEFAULT_BATCH_SIZE
) {

    init {
        require(batchSize > 0) { "batchSize must be positive, was $batchSize" }
    }

    private data class EntryDigest(
        val sha256: String,
        val byteSize: Long
    )

    private data class PassOneScan(
        val manifestBytes: ByteArray?,
        val digestsByPath: Map<String, EntryDigest>,
        val scanErrors: List<ImportFailure>
    )

    private class ZipImportSession(
        val openZipStream: () -> InputStream,
        val manifest: ExportManifest,
        val mode: ImportMode,
        val target: ImportTarget,
        val startNanos: Long,
        val job: Job?,
        val onProgress: (ImportProgress) -> Unit
    ) {
        val totalSteps: Int = manifest.files.size + 1
        var completedSteps: Int = 1
        var importedEvents: Long = 0L
        var importedRollups: Long = 0L
        var importedTasks: Long = 0L
        var importedSleepNights: Long = 0L
        var importedJournalEntries: Long = 0L
        var restoredFiles: Int = 0
        val errors: MutableList<ImportFailure> = mutableListOf()

        fun checkActive() {
            job?.ensureActive()
        }

        fun reportStage(stage: String) {
            onProgress(ImportProgress(stage = stage, completedSteps = completedSteps, totalSteps = totalSteps))
        }
    }

    suspend fun importZip(
        openZipStream: () -> InputStream,
        mode: ImportMode,
        target: ImportTarget,
        onProgress: (ImportProgress) -> Unit = {}
    ): ImportResult {
        val startNanos = System.nanoTime()
        val job = currentCoroutineContext()[Job]

        return try {
            onProgress(ImportProgress(stage = "Verifying archive integrity", completedSteps = 0, totalSteps = 1))
            val verification = verifyArchiveBeforeImport(openZipStream, mode, startNanos, job)
            if (verification.failureResult != null) {
                return verification.failureResult
            }

            val session = ZipImportSession(
                openZipStream = openZipStream,
                manifest = verification.manifest!!,
                mode = mode,
                target = target,
                startNanos = startNanos,
                job = job,
                onProgress = onProgress
            )
            executeArchiveImport(session)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ImportResult(
                success = false,
                mode = mode,
                errors = listOf(
                    ImportFailure(
                        code = ImportErrorCode.IO_ERROR,
                        message = e.message ?: "I/O error while reading export archive."
                    )
                ),
                durationMs = elapsedMillis(startNanos)
            )
        } catch (e: Exception) {
            ImportResult(
                success = false,
                mode = mode,
                errors = listOf(
                    ImportFailure(
                        code = ImportErrorCode.IO_ERROR,
                        message = e.message ?: e::class.java.simpleName
                    )
                ),
                durationMs = elapsedMillis(startNanos)
            )
        }
    }

    private data class VerificationOutcome(
        val manifest: ExportManifest? = null,
        val failureResult: ImportResult? = null
    )

    private fun verifyArchiveBeforeImport(
        openZipStream: () -> InputStream,
        mode: ImportMode,
        startNanos: Long,
        job: Job?
    ): VerificationOutcome {
        val scan = scanAndHashArchive(openZipStream, job)
        if (scan.scanErrors.isNotEmpty()) {
            return VerificationOutcome(
                failureResult = ImportResult(
                    success = false,
                    mode = mode,
                    errors = scan.scanErrors,
                    durationMs = elapsedMillis(startNanos)
                )
            )
        }

        val manifestRaw = scan.manifestBytes
            ?: return VerificationOutcome(
                failureResult = ImportResult(
                    success = false,
                    mode = mode,
                    errors = listOf(
                        ImportFailure(
                            code = ImportErrorCode.MISSING_MANIFEST,
                            filePath = LifeOsExporter.FILE_MANIFEST_JSON,
                            message = "Archive is missing ${LifeOsExporter.FILE_MANIFEST_JSON}."
                        )
                    ),
                    durationMs = elapsedMillis(startNanos)
                )
            )

        val manifest = runCatching {
            json.decodeFromString<ExportManifest>(
                String(manifestRaw, StandardCharsets.UTF_8)
            )
        }.getOrElse { parseErr ->
            return VerificationOutcome(
                failureResult = ImportResult(
                    success = false,
                    mode = mode,
                    errors = listOf(
                        ImportFailure(
                            code = ImportErrorCode.INVALID_MANIFEST,
                            filePath = LifeOsExporter.FILE_MANIFEST_JSON,
                            message = "Unable to parse manifest.json: ${parseErr.message ?: parseErr::class.java.simpleName}"
                        )
                    ),
                    durationMs = elapsedMillis(startNanos)
                )
            )
        }

        val validationErrors = validateManifestEntries(manifest, scan.digestsByPath, job)
        if (validationErrors.isNotEmpty()) {
            return VerificationOutcome(
                failureResult = ImportResult(
                    success = false,
                    mode = mode,
                    errors = validationErrors,
                    durationMs = elapsedMillis(startNanos)
                )
            )
        }

        return VerificationOutcome(manifest = manifest)
    }

    private fun validateManifestEntries(
        manifest: ExportManifest,
        digestsByPath: Map<String, EntryDigest>,
        job: Job?
    ): List<ImportFailure> {
        if (manifest.schemaVersion < 1 || manifest.schemaVersion > EventEnvelope.CURRENT_SCHEMA_VERSION) {
            return listOf(
                ImportFailure(
                    code = ImportErrorCode.UNSUPPORTED_SCHEMA_VERSION,
                    filePath = LifeOsExporter.FILE_MANIFEST_JSON,
                    message = "Unsupported schema_version ${manifest.schemaVersion} " +
                        "(max supported: ${EventEnvelope.CURRENT_SCHEMA_VERSION})."
                )
            )
        }

        val validationErrors = mutableListOf<ImportFailure>()
        for (expected in manifest.files) {
            job?.ensureActive()
            val normalizedPath = normalizeSafeArchivePath(expected.path)
            if (normalizedPath == null) {
                validationErrors.add(
                    ImportFailure(
                        code = ImportErrorCode.INVALID_MANIFEST,
                        filePath = expected.path,
                        message = "Unsafe file path in manifest: ${expected.path}"
                    )
                )
                continue
            }

            val actual = digestsByPath[normalizedPath]
            if (actual == null) {
                validationErrors.add(
                    ImportFailure(
                        code = ImportErrorCode.MISSING_ARCHIVE_FILE,
                        filePath = expected.path,
                        message = "Missing file listed in manifest: ${expected.path}"
                    )
                )
                continue
            }

            if (
                !actual.sha256.equals(expected.sha256, ignoreCase = true) ||
                actual.byteSize != expected.byteSize
            ) {
                validationErrors.add(
                    ImportFailure(
                        code = ImportErrorCode.CHECKSUM_MISMATCH,
                        filePath = expected.path,
                        message = "Checksum or size mismatch for ${expected.path} " +
                            "(expected ${expected.byteSize}B/${expected.sha256.take(12)}, " +
                            "actual ${actual.byteSize}B/${actual.sha256.take(12)})."
                    )
                )
            }
        }
        return validationErrors
    }

    private suspend fun executeArchiveImport(session: ZipImportSession): ImportResult {
        session.reportStage("Integrity verified")

        if (session.mode == ImportMode.REPLACE_ALL) {
            session.checkActive()
            session.reportStage("Clearing existing local data")
            session.target.clearAllForReplace()
        }

        val manifestPaths = session.manifest.files
            .mapNotNull { normalizeSafeArchivePath(it.path) }
            .toSet()

        val zis = ZipInputStream(BufferedInputStream(session.openZipStream(), IO_BUFFER_SIZE))
        try {
            while (true) {
                session.checkActive()
                val entry = zis.nextEntry ?: break
                if (entry.isDirectory) {
                    zis.closeEntry()
                    continue
                }

                val path = normalizeSafeArchivePath(entry.name)
                if (path == null || path == LifeOsExporter.FILE_MANIFEST_JSON || path !in manifestPaths) {
                    zis.closeEntry()
                    continue
                }

                session.reportStage("Importing $path")
                dispatchArchiveEntry(session, path, NonClosingInputStream(zis))
                zis.closeEntry()
                session.completedSteps++
            }
        } finally {
            zis.close()
        }

        session.onProgress(
            ImportProgress(
                stage = "Import complete",
                completedSteps = session.totalSteps,
                totalSteps = session.totalSteps
            )
        )

        return ImportResult(
            success = session.errors.isEmpty(),
            mode = session.mode,
            importedEvents = session.importedEvents,
            importedRollups = session.importedRollups,
            importedTasks = session.importedTasks,
            importedSleepNights = session.importedSleepNights,
            importedJournalEntries = session.importedJournalEntries,
            restoredFiles = session.restoredFiles,
            errors = session.errors.toList(),
            durationMs = elapsedMillis(session.startNanos)
        )
    }

    private suspend fun dispatchArchiveEntry(
        session: ZipImportSession,
        path: String,
        input: InputStream
    ) {
        when (path) {
            LifeOsExporter.FILE_EVENTS_JSONL,
            LifeOsExporter.FILE_DAILY_ROLLUPS_CSV,
            LifeOsExporter.FILE_TASKS_CSV -> dispatchCoreTableEntry(session, path, input)

            LifeOsExporter.FILE_SLEEP_NIGHTS_CSV,
            LifeOsExporter.FILE_JOURNAL_ENTRIES_CSV -> dispatchSleepOrJournalEntry(session, path, input)

            LifeOsExporter.FILE_DATA_DICTIONARY -> {
                // Documentation only; nothing to persist.
            }

            else -> dispatchMirrorOrMediaEntry(session, path, input)
        }
    }

    private suspend fun dispatchCoreTableEntry(
        session: ZipImportSession,
        path: String,
        input: InputStream
    ) {
        when (path) {
            LifeOsExporter.FILE_EVENTS_JSONL -> {
                session.importedEvents += importEventsJsonl(session, input, path)
            }

            LifeOsExporter.FILE_DAILY_ROLLUPS_CSV -> {
                session.importedRollups += importDailyRollupsCsv(session, input, path)
            }

            LifeOsExporter.FILE_TASKS_CSV -> {
                session.importedTasks += importTasksCsv(session, input, path)
            }
        }
    }

    private suspend fun dispatchSleepOrJournalEntry(
        session: ZipImportSession,
        path: String,
        input: InputStream
    ) {
        when (path) {
            LifeOsExporter.FILE_SLEEP_NIGHTS_CSV -> {
                session.importedSleepNights += importSleepNightsCsv(session, input, path)
            }

            LifeOsExporter.FILE_JOURNAL_ENTRIES_CSV -> {
                session.importedJournalEntries += importJournalEntriesCsv(session, input, path)
            }
        }
    }

    private suspend fun dispatchMirrorOrMediaEntry(
        session: ZipImportSession,
        path: String,
        input: InputStream
    ) {
        val relativeEncryptedPath = mapArchivePathToEncryptedRelativePath(path) ?: return
        session.target.writeEncryptedMirrorOrMedia(
            relativeEncryptedPath = relativeEncryptedPath,
            input = input
        )
        session.restoredFiles++
    }

    private fun scanAndHashArchive(
        openZipStream: () -> InputStream,
        job: Job?
    ): PassOneScan {
        var manifestBytes: ByteArray? = null
        val digests = LinkedHashMap<String, EntryDigest>()
        val errors = mutableListOf<ImportFailure>()
        val buffer = ByteArray(IO_BUFFER_SIZE)

        ZipInputStream(BufferedInputStream(openZipStream(), IO_BUFFER_SIZE)).use { zis ->
            while (true) {
                job?.ensureActive()
                val entry = zis.nextEntry ?: break
                if (entry.isDirectory) {
                    zis.closeEntry()
                    continue
                }

                val path = normalizeSafeArchivePath(entry.name)
                if (path == null) {
                    errors.add(
                        ImportFailure(
                            code = ImportErrorCode.MALFORMED_RECORD,
                            filePath = entry.name,
                            message = "Unsafe ZIP entry path rejected: ${entry.name}"
                        )
                    )
                    zis.closeEntry()
                    continue
                }

                if (path == LifeOsExporter.FILE_MANIFEST_JSON) {
                    val out = ByteArrayOutputStream()
                    var total = 0L
                    while (true) {
                        job?.ensureActive()
                        val read = zis.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_MANIFEST_BYTES) {
                            errors.add(
                                ImportFailure(
                                    code = ImportErrorCode.INVALID_MANIFEST,
                                    filePath = path,
                                    message = "manifest.json exceeds maximum allowed size."
                                )
                            )
                            break
                        }
                        out.write(buffer, 0, read)
                    }
                    manifestBytes = out.toByteArray()
                } else {
                    val digest = MessageDigest.getInstance("SHA-256")
                    var byteCount = 0L
                    while (true) {
                        job?.ensureActive()
                        val read = zis.read(buffer)
                        if (read <= 0) break
                        digest.update(buffer, 0, read)
                        byteCount += read.toLong()
                    }
                    digests[path] = EntryDigest(
                        sha256 = toHexString(digest.digest()),
                        byteSize = byteCount
                    )
                }

                zis.closeEntry()
            }
        }

        return PassOneScan(
            manifestBytes = manifestBytes,
            digestsByPath = digests,
            scanErrors = errors
        )
    }

    private suspend fun importEventsJsonl(
        session: ZipImportSession,
        input: InputStream,
        filePath: String
    ): Long {
        val reader = BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8), IO_BUFFER_SIZE)
        val batch = ArrayList<EventEntity>(batchSize)
        var imported = 0L
        var lineNumber = 0L

        while (true) {
            session.checkActive()
            val line = reader.readLine() ?: break
            lineNumber++
            if (line.isBlank()) continue

            val envelope = runCatching {
                json.decodeFromString<EventEnvelope>(line)
            }.getOrElse { ex ->
                session.errors.add(
                    ImportFailure(
                        code = ImportErrorCode.MALFORMED_RECORD,
                        filePath = filePath,
                        message = "Line $lineNumber: ${ex.message ?: "invalid EventEnvelope JSON"}"
                    )
                )
                null
            } ?: continue

            if (envelope.schemaVersion < 1 || envelope.schemaVersion > EventEnvelope.CURRENT_SCHEMA_VERSION) {
                session.errors.add(
                    ImportFailure(
                        code = ImportErrorCode.UNSUPPORTED_SCHEMA_VERSION,
                        filePath = filePath,
                        message = "Line $lineNumber: unsupported event schema_version ${envelope.schemaVersion}."
                    )
                )
                continue
            }

            batch.add(envelope.toEntity(json))
            if (batch.size >= batchSize) {
                session.target.insertEvents(batch.toList())
                imported += batch.size.toLong()
                batch.clear()
            }
        }

        if (batch.isNotEmpty()) {
            session.target.insertEvents(batch.toList())
            imported += batch.size.toLong()
            batch.clear()
        }

        return imported
    }

    private suspend fun importDailyRollupsCsv(
        session: ZipImportSession,
        input: InputStream,
        filePath: String
    ): Long {
        val csv = StreamingCsvReader(
            BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8), IO_BUFFER_SIZE)
        )
        val headers = csv.readNextRow() ?: return 0L
        val col = headers.withIndex().associate { it.value.trim() to it.index }

        val batch = ArrayList<DailyRollupEntity>(batchSize)
        var imported = 0L
        var rowNum = 1L

        while (true) {
            session.checkActive()
            val row = try {
                csv.readNextRow() ?: break
            } catch (ex: IllegalArgumentException) {
                session.errors.add(
                    ImportFailure(
                        code = ImportErrorCode.MALFORMED_RECORD,
                        filePath = filePath,
                        message = "Row ${rowNum + 1}: ${ex.message ?: "malformed CSV row"}"
                    )
                )
                break
            }
            rowNum++

            val entity = parseRollupRow(row, col, filePath, rowNum, session.errors) ?: continue
            batch.add(entity)
            if (batch.size >= batchSize) {
                session.target.upsertRollups(batch.toList())
                imported += batch.size.toLong()
                batch.clear()
            }
        }

        if (batch.isNotEmpty()) {
            session.target.upsertRollups(batch.toList())
            imported += batch.size.toLong()
            batch.clear()
        }

        return imported
    }

    private suspend fun importTasksCsv(
        session: ZipImportSession,
        input: InputStream,
        filePath: String
    ): Long {
        val csv = StreamingCsvReader(
            BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8), IO_BUFFER_SIZE)
        )
        val headers = csv.readNextRow() ?: return 0L
        val col = headers.withIndex().associate { it.value.trim() to it.index }

        val batch = ArrayList<TaskInstanceEntity>(batchSize)
        var imported = 0L
        var rowNum = 1L

        while (true) {
            session.checkActive()
            val row = try {
                csv.readNextRow() ?: break
            } catch (ex: IllegalArgumentException) {
                session.errors.add(
                    ImportFailure(
                        code = ImportErrorCode.MALFORMED_RECORD,
                        filePath = filePath,
                        message = "Row ${rowNum + 1}: ${ex.message ?: "malformed CSV row"}"
                    )
                )
                break
            }
            rowNum++

            val entity = parseTaskRow(row, col, filePath, rowNum, session.errors) ?: continue
            batch.add(entity)
            if (batch.size >= batchSize) {
                session.target.upsertTaskInstances(batch.toList())
                imported += batch.size.toLong()
                batch.clear()
            }
        }

        if (batch.isNotEmpty()) {
            session.target.upsertTaskInstances(batch.toList())
            imported += batch.size.toLong()
            batch.clear()
        }

        return imported
    }

    private suspend fun importSleepNightsCsv(
        session: ZipImportSession,
        input: InputStream,
        filePath: String
    ): Long {
        val csv = StreamingCsvReader(
            BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8), IO_BUFFER_SIZE)
        )
        val headers = csv.readNextRow() ?: return 0L
        val col = headers.withIndex().associate { it.value.trim() to it.index }

        val batch = ArrayList<SleepNightEntity>(batchSize)
        var imported = 0L
        var rowNum = 1L

        while (true) {
            session.checkActive()
            val row = try {
                csv.readNextRow() ?: break
            } catch (ex: IllegalArgumentException) {
                session.errors.add(
                    ImportFailure(
                        code = ImportErrorCode.MALFORMED_RECORD,
                        filePath = filePath,
                        message = "Row ${rowNum + 1}: ${ex.message ?: "malformed CSV row"}"
                    )
                )
                break
            }
            rowNum++

            val entity = parseSleepNightRow(row, col, filePath, rowNum, session.errors) ?: continue
            batch.add(entity)
            if (batch.size >= batchSize) {
                session.target.upsertSleepNights(batch.toList())
                imported += batch.size.toLong()
                batch.clear()
            }
        }

        if (batch.isNotEmpty()) {
            session.target.upsertSleepNights(batch.toList())
            imported += batch.size.toLong()
            batch.clear()
        }

        return imported
    }

    private suspend fun importJournalEntriesCsv(
        session: ZipImportSession,
        input: InputStream,
        filePath: String
    ): Long {
        val csv = StreamingCsvReader(
            BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8), IO_BUFFER_SIZE)
        )
        val headers = csv.readNextRow() ?: return 0L
        val col = headers.withIndex().associate { it.value.trim() to it.index }

        val batch = ArrayList<JournalEntryEntity>(batchSize)
        var imported = 0L
        var rowNum = 1L

        while (true) {
            session.checkActive()
            val row = try {
                csv.readNextRow() ?: break
            } catch (ex: IllegalArgumentException) {
                session.errors.add(
                    ImportFailure(
                        code = ImportErrorCode.MALFORMED_RECORD,
                        filePath = filePath,
                        message = "Row ${rowNum + 1}: ${ex.message ?: "malformed CSV row"}"
                    )
                )
                break
            }
            rowNum++

            val entity = parseJournalRow(row, col, filePath, rowNum, session.errors) ?: continue
            batch.add(entity)
            if (batch.size >= batchSize) {
                session.target.upsertJournalEntries(batch.toList())
                imported += batch.size.toLong()
                batch.clear()
            }
        }

        if (batch.isNotEmpty()) {
            session.target.upsertJournalEntries(batch.toList())
            imported += batch.size.toLong()
            batch.clear()
        }

        return imported
    }

    private fun parseRollupRow(
        row: List<String>,
        col: Map<String, Int>,
        filePath: String,
        rowNum: Long,
        errors: MutableList<ImportFailure>
    ): DailyRollupEntity? = runCatching {
        val localDate = row.cell(col, "local_date")?.takeIf { it.isNotBlank() }
            ?: error("missing local_date")
        val schemaVersion = row.cell(col, "schema_version")?.toIntOrNull()
            ?: EventEnvelope.CURRENT_SCHEMA_VERSION
        val rollupVersion = row.cell(col, "rollup_version")?.toIntOrNull()
            ?: DailyRollupMetrics.CURRENT_ROLLUP_VERSION

        val topAppsRaw = row.cell(col, "top_apps_json")
        val topApps = if (topAppsRaw.isNullOrBlank()) {
            emptyList()
        } else {
            json.decodeFromString<List<AppUsageSummary>>(topAppsRaw)
        }

        val topDomainsRaw = row.cell(col, "top_domains_json")
        val topDomains = if (topDomainsRaw.isNullOrBlank()) {
            emptyList()
        } else {
            json.decodeFromString<List<DomainVisitSummary>>(topDomainsRaw)
        }

        val metrics = DailyRollupMetrics(
            schemaVersion = schemaVersion,
            rollupVersion = rollupVersion,
            localDate = localDate,
            computedAtUtc = row.cell(col, "computed_at_utc")?.toLongOrNull() ?: 0L,
            totalScreenOnMs = row.cell(col, "total_screen_on_ms")?.toLongOrNull() ?: 0L,
            totalAppForegroundMs = row.cell(col, "total_app_foreground_ms")?.toLongOrNull() ?: 0L,
            unlockCount = row.cell(col, "unlock_count")?.toIntOrNull() ?: 0,
            screenOnCount = row.cell(col, "screen_on_count")?.toIntOrNull() ?: 0,
            topApps = topApps,
            tasksDone = row.cell(col, "tasks_done")?.toIntOrNull() ?: 0,
            tasksDoneLate = row.cell(col, "tasks_done_late")?.toIntOrNull() ?: 0,
            tasksMissed = row.cell(col, "tasks_missed")?.toIntOrNull() ?: 0,
            tasksOpen = row.cell(col, "tasks_open")?.toIntOrNull() ?: 0,
            checkInCount = row.cell(col, "checkin_count")?.toIntOrNull() ?: 0,
            avgMood = row.cell(col, "avg_mood")?.toDoubleOrNull(),
            avgEnergy = row.cell(col, "avg_energy")?.toDoubleOrNull(),
            avgStress = row.cell(col, "avg_stress")?.toDoubleOrNull(),
            sleepBedTs = row.cell(col, "sleep_bed_ts")?.toLongOrNull(),
            sleepWakeTs = row.cell(col, "sleep_wake_ts")?.toLongOrNull(),
            sleepDurationMs = row.cell(col, "sleep_duration_ms")?.toLongOrNull(),
            sleepConfidence = row.cell(col, "sleep_confidence")?.toFloatOrNull(),
            sleepVerified = row.cell(col, "sleep_verified")?.toBooleanStrictOrNull(),
            webVisitCount = row.cell(col, "web_visit_count")?.toIntOrNull() ?: 0,
            webUnavailableCount = row.cell(col, "web_unavailable_count")?.toIntOrNull() ?: 0,
            topDomains = topDomains,
            notificationCount = row.cell(col, "notification_count")?.toIntOrNull() ?: 0,
            stepCount = row.cell(col, "step_count")?.toIntOrNull() ?: 0
        )

        DailyRollupEntity(
            localDate = localDate,
            metrics = json.encodeToString(metrics),
            rollupVersion = rollupVersion
        )
    }.getOrElse { ex ->
        errors.add(
            ImportFailure(
                code = ImportErrorCode.MALFORMED_RECORD,
                filePath = filePath,
                message = "Row $rowNum: ${ex.message ?: "invalid daily_rollups row"}"
            )
        )
        null
    }

    private fun parseTaskRow(
        row: List<String>,
        col: Map<String, Int>,
        filePath: String,
        rowNum: Long,
        errors: MutableList<ImportFailure>
    ): TaskInstanceEntity? = runCatching {
        val date = row.cell(col, "date")?.takeIf { it.isNotBlank() }
            ?: error("missing date")
        val title = row.cell(col, "title") ?: error("missing title")
        val status = row.cell(col, "status")?.takeIf { it.isNotBlank() }
            ?: error("missing status")
        val originDate = row.cell(col, "origin_date")?.takeIf { it.isNotBlank() } ?: date

        TaskInstanceEntity(
            id = row.cell(col, "id")?.toLongOrNull() ?: 0L,
            date = date,
            templateId = row.cell(col, "template_id")?.toLongOrNull(),
            title = title,
            status = status,
            completedTs = row.cell(col, "completed_ts")?.toLongOrNull(),
            originDate = originDate,
            daysOverdue = row.cell(col, "days_overdue")?.toIntOrNull() ?: 0,
            carryOver = row.cell(col, "carry_over")?.toBooleanStrictOrNull() ?: false,
            isExtra = row.cell(col, "is_extra")?.toBooleanStrictOrNull() ?: false
        )
    }.getOrElse { ex ->
        errors.add(
            ImportFailure(
                code = ImportErrorCode.MALFORMED_RECORD,
                filePath = filePath,
                message = "Row $rowNum: ${ex.message ?: "invalid tasks row"}"
            )
        )
        null
    }

    private fun parseSleepNightRow(
        row: List<String>,
        col: Map<String, Int>,
        filePath: String,
        rowNum: Long,
        errors: MutableList<ImportFailure>
    ): SleepNightEntity? = runCatching {
        val nightDate = row.cell(col, "night_date")?.takeIf { it.isNotBlank() }
            ?: error("missing night_date")
        val bedTs = row.cell(col, "bed_ts")?.toLongOrNull() ?: error("missing bed_ts")
        val wakeTs = row.cell(col, "wake_ts")?.toLongOrNull() ?: error("missing wake_ts")
        val source = row.cell(col, "source")?.takeIf { it.isNotBlank() } ?: "auto"
        val confidence = row.cell(col, "confidence")?.toFloatOrNull() ?: 0f
        val engineVersion = row.cell(col, "engine_version")?.toIntOrNull() ?: 1

        SleepNightEntity(
            id = row.cell(col, "id")?.toLongOrNull() ?: 0L,
            nightDate = nightDate,
            bedTs = bedTs,
            wakeTs = wakeTs,
            source = source,
            confidence = confidence,
            verified = row.cell(col, "verified")?.toBooleanStrictOrNull() ?: false,
            awakenings = row.cell(col, "awakenings")?.toIntOrNull() ?: 0,
            nap = row.cell(col, "nap")?.toBooleanStrictOrNull() ?: false,
            engineVersion = engineVersion
        )
    }.getOrElse { ex ->
        errors.add(
            ImportFailure(
                code = ImportErrorCode.MALFORMED_RECORD,
                filePath = filePath,
                message = "Row $rowNum: ${ex.message ?: "invalid sleep_nights row"}"
            )
        )
        null
    }

    private fun parseJournalRow(
        row: List<String>,
        col: Map<String, Int>,
        filePath: String,
        rowNum: Long,
        errors: MutableList<ImportFailure>
    ): JournalEntryEntity? = runCatching {
        val localDate = row.cell(col, "local_date")?.takeIf { it.isNotBlank() }
            ?: error("missing local_date")
        val answersJson = row.cell(col, "answers_json").orEmpty()
        val freeText = row.cell(col, "free_text").orEmpty()
        val mood = row.cell(col, "mood")?.toIntOrNull()

        JournalEntryEntity(
            id = row.cell(col, "id")?.toLongOrNull() ?: 0L,
            localDate = localDate,
            answers = answersJson,
            freeText = freeText,
            mood = mood
        )
    }.getOrElse { ex ->
        errors.add(
            ImportFailure(
                code = ImportErrorCode.MALFORMED_RECORD,
                filePath = filePath,
                message = "Row $rowNum: ${ex.message ?: "invalid journal_entries row"}"
            )
        )
        null
    }

    private fun elapsedMillis(startNanos: Long): Long =
        (System.nanoTime() - startNanos) / 1_000_000L

    private fun List<String>.cell(colMap: Map<String, Int>, name: String): String? {
        val idx = colMap[name] ?: return null
        if (idx !in indices) return null
        return unneutralizeFormula(this[idx])
    }

    /**
     * Reverses [CsvWriterHelper.neutralizeFormula] only when a leading `'` was introduced to guard
     * a formula-injection prefix (`=`, `+`, `-`, `@`, `\t`, `\r`, or whitespace-trimmed `= + - @`).
     */
    internal fun unneutralizeFormula(value: String): String {
        if (value.length < 2 || value[0] != '\'') return value
        val withoutPrefix = value.substring(1)
        return if (CsvWriterHelper.neutralizeFormula(withoutPrefix) == value) {
            withoutPrefix
        } else {
            value
        }
    }

    /**
     * Maps an archive entry path (`LifeLog/...` or `media/{yyyy-MM-dd}/...`) back to the canonical
     * relative path beneath `filesDir/LifeLog/` used for storage and `StorageCipher` AAD.
     */
    internal fun mapArchivePathToEncryptedRelativePath(archivePath: String): String? {
        val lifelogPrefix = "${LifeOsExporter.LIFELOG_DIR_PREFIX}/"
        if (archivePath.startsWith(lifelogPrefix)) {
            val rel = archivePath.removePrefix(lifelogPrefix)
            val normalized = normalizeSafeArchivePath(rel) ?: return null
            if (normalized == "_meta" || normalized.startsWith("_meta/")) {
                return null
            }
            return normalized
        }
        val datedMediaMatch = ARCHIVE_DATED_MEDIA_REGEX.matchEntire(archivePath)
        if (datedMediaMatch != null) {
            val date = datedMediaMatch.groupValues[1]
            val mediaFileRel = datedMediaMatch.groupValues[2]
            return normalizeSafeArchivePath("days/$date/media/$mediaFileRel")
        }
        if (archivePath.startsWith("media/")) {
            return normalizeSafeArchivePath(archivePath)
        }
        return null
    }

    private fun normalizeSafeArchivePath(rawPath: String): String? {
        if (rawPath.isBlank()) return null
        val normalized = rawPath.replace('\\', '/')
        if (normalized.startsWith('/') || normalized.contains(':')) return null
        val segments = normalized.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
        return normalized
    }

    private fun toHexString(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    /**
     * Prevents downstream readers/writers from closing the outer [ZipInputStream] when processing
     * an individual entry.
     */
    private class NonClosingInputStream(delegate: InputStream) : FilterInputStream(delegate) {
        override fun close() {
            // Intentionally no-op; caller closes the ZipEntry and ZipInputStream.
        }
    }

    /**
     * Streaming RFC 4180 CSV reader that handles quoted multiline fields, doubled quotes (`""`),
     * CRLF/LF line endings, and trailing empty fields in O(single row) memory.
     */
    internal class StreamingCsvReader(private val reader: Reader) {

        private var pushbackChar: Int = NO_PUSHBACK

        fun readNextRow(): List<String>? {
            val fields = mutableListOf<String>()
            val current = StringBuilder()
            var inQuotes = false
            var sawAnyCharInRow = false
            var pendingFieldAfterComma = false

            while (true) {
                val chInt = readChar()
                if (chInt == -1) {
                    if (inQuotes) {
                        throw IllegalArgumentException("Unterminated quoted CSV field at end of file.")
                    }
                    if (!sawAnyCharInRow) {
                        return null
                    }
                    if (current.isNotEmpty() || pendingFieldAfterComma || fields.isNotEmpty()) {
                        fields.add(current.toString())
                    }
                    return fields
                }

                val ch = chInt.toChar()

                if (inQuotes) {
                    if (ch == '"') {
                        val next = readChar()
                        if (next == '"'.code) {
                            current.append('"')
                        } else {
                            inQuotes = false
                            if (next != -1) {
                                pushbackChar = next
                            }
                        }
                    } else {
                        current.append(ch)
                    }
                    continue
                }

                when (ch) {
                    '"' -> {
                        if (current.isEmpty()) {
                            inQuotes = true
                            sawAnyCharInRow = true
                            pendingFieldAfterComma = false
                        } else {
                            current.append(ch)
                            sawAnyCharInRow = true
                        }
                    }

                    ',' -> {
                        fields.add(current.toString())
                        current.setLength(0)
                        sawAnyCharInRow = true
                        pendingFieldAfterComma = true
                    }

                    '\r' -> {
                        val next = readChar()
                        if (next != '\n'.code && next != -1) {
                            pushbackChar = next
                        }
                        if (sawAnyCharInRow) {
                            fields.add(current.toString())
                            return fields
                        }
                    }

                    '\n' -> {
                        if (sawAnyCharInRow) {
                            fields.add(current.toString())
                            return fields
                        }
                    }

                    else -> {
                        current.append(ch)
                        sawAnyCharInRow = true
                        pendingFieldAfterComma = false
                    }
                }
            }
        }

        private fun readChar(): Int {
            if (pushbackChar != NO_PUSHBACK) {
                val c = pushbackChar
                pushbackChar = NO_PUSHBACK
                return c
            }
            return reader.read()
        }

        private companion object {
            const val NO_PUSHBACK = -2
        }
    }

    companion object {
        const val DEFAULT_BATCH_SIZE = 500
        private const val IO_BUFFER_SIZE = 8 * 1024
        private const val MAX_MANIFEST_BYTES = 16L * 1024L * 1024L
        private val ARCHIVE_DATED_MEDIA_REGEX = Regex("""^media/(\d{4}-\d{2}-\d{2})/(.+)$""")
        private val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
