package app.lifeos.export

import app.lifeos.core.db.entity.DailyRollupEntity
import app.lifeos.core.db.entity.EventEntity
import app.lifeos.core.db.entity.JournalEntryEntity
import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.files.DayFileWriter
import app.lifeos.core.files.DaySnapshot
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.rollups.AppUsageSummary
import app.lifeos.core.rollups.DailyRollupMetrics
import app.lifeos.core.rollups.WeeklyTrendsCalculator
import app.lifeos.core.tasks.TaskStatus
import app.lifeos.security.NoOpCipher
import app.lifeos.security.StorageCipher
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream

class LifeOsExporterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json: Json = EventEnvelope.DefaultJson

    @Test
    fun csvWriterHelper_neutralizesFormulaInjectionAndEscapesRfc4180() {
        assertEquals("plain", CsvWriterHelper.escapeField("plain"))
        assertEquals("", CsvWriterHelper.escapeField(null))
        assertEquals("'=SUM(A1)", CsvWriterHelper.escapeField("=SUM(A1)"))
        assertEquals("'+1", CsvWriterHelper.escapeField("+1"))
        assertEquals("'-cmd", CsvWriterHelper.escapeField("-cmd"))
        assertEquals("'@user", CsvWriterHelper.escapeField("@user"))
        assertEquals("' =1", CsvWriterHelper.escapeField(" =1"))
        assertEquals("'\tindented", CsvWriterHelper.escapeField("\tindented"))
        assertEquals("\"'\\rleading\"".replace("\\r", "\r"), CsvWriterHelper.escapeField("\rleading"))
        assertEquals("\"hello, \"\"world\"\"\"", CsvWriterHelper.escapeField("hello, \"world\""))
        assertEquals("\"'=A1,B2\nline2\"", CsvWriterHelper.escapeField("=A1,B2\nline2"))
    }

    @Test
    fun fullZipExport_verifiesManifestChecksumsSchemaVersionsAndDecryptedMediaToggle() = runBlocking {
        val xorCipher = XorTestCipher(0x5A)
        val lifeLogRoot = tempFolder.newFolder("LifeLog")
        val date = "2026-12-09"
        val ts = Instant.parse("2026-12-09T08:00:00Z").toEpochMilli()

        val event = EventEnvelope(
            id = "ev-1",
            tsUtc = ts,
            tzOffsetMin = 330,
            localDate = date,
            stream = EventStreams.SCREEN,
            type = "SCREEN_INTERACTIVE",
            payload = buildJsonObject { put("package_name", JsonPrimitive("android")) },
            source = "usage_stats",
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = "0.1.0-alpha01"
        )
        val rollupMetrics = DailyRollupMetrics(
            localDate = date,
            computedAtUtc = ts + 60_000L,
            totalScreenOnMs = 3_600_000L,
            totalAppForegroundMs = 3_000_000L,
            unlockCount = 24,
            screenOnCount = 30,
            topApps = listOf(AppUsageSummary("com.example.app", 1_800_000L, 5)),
            tasksDone = 3,
            tasksOpen = 1,
            checkInCount = 2,
            avgMood = 4.5,
            avgEnergy = 4.0,
            avgStress = 2.0,
            sleepBedTs = ts - 8 * 3_600_000L,
            sleepWakeTs = ts,
            sleepDurationMs = 8 * 3_600_000L,
            sleepConfidence = 0.92f,
            sleepVerified = true
        )
        val rollupEntity = DailyRollupEntity(
            localDate = date,
            metrics = json.encodeToString(rollupMetrics),
            rollupVersion = DailyRollupMetrics.CURRENT_ROLLUP_VERSION
        )
        val taskEntity = TaskInstanceEntity(
            id = 1L,
            date = date,
            templateId = 10L,
            title = "=SUM(A1), \"Task\"",
            status = TaskStatus.DONE,
            completedTs = ts + 1_000L,
            originDate = date,
            daysOverdue = 0,
            carryOver = false,
            isExtra = false
        )
        val sleepEntity = SleepNightEntity(
            id = 2L,
            nightDate = date,
            bedTs = ts - 8 * 3_600_000L,
            wakeTs = ts,
            source = "auto",
            confidence = 0.92f,
            verified = true,
            awakenings = 1,
            nap = false,
            engineVersion = 1
        )
        val journalEntity = JournalEntryEntity(
            id = 3L,
            localDate = date,
            answers = """{"1":{"question_text":"Highlight?","answer":"Shipped export"}}""",
            freeText = "+Great day,\nshipped!",
            mood = 5
        )

        // Write encrypted day mirror & encrypted media attachment via XorTestCipher
        val dayWriter = DayFileWriter(rootDir = lifeLogRoot, cipher = xorCipher, json = json)
        dayWriter.writeDay(
            DaySnapshot(
                localDate = date,
                events = listOf(event),
                rollupJson = rollupEntity.metrics
            )
        )
        val mediaRelPath = "days/$date/media/photo_091010.webp"
        val mediaFile = File(lifeLogRoot, mediaRelPath)
        mediaFile.parentFile?.mkdirs()
        val expectedPlainMedia = "FAKE_WEBP_BYTES_1234567890".toByteArray(StandardCharsets.UTF_8)
        mediaFile.writeBytes(
            xorCipher.encrypt(expectedPlainMedia, mediaRelPath.toByteArray(StandardCharsets.UTF_8))
        )

        val dataSource = InMemoryExportDataSource(
            events = listOf(event.toEntity(json)),
            rollups = listOf(rollupEntity),
            tasks = listOf(taskEntity),
            sleepNights = listOf(sleepEntity),
            journalEntries = listOf(journalEntity),
            lifeLogRootDir = lifeLogRoot,
            cipher = xorCipher
        )

        val progressUpdates = mutableListOf<ExportProgress>()
        val exporter = LifeOsExporter(json = json, pageSize = 2)
        val zipBytesOut = ByteArrayOutputStream()
        val result = exporter.export(
            request = ExportRequest(
                format = ExportFormat.FULL_ZIP,
                startDate = date,
                endDate = date,
                includeMedia = true
            ),
            output = zipBytesOut,
            dataSource = dataSource,
            appVersion = "0.1.0-alpha01",
            exportedAtMs = ts + 120_000L,
            onProgress = { progressUpdates.add(it) }
        )

        assertTrue(progressUpdates.isNotEmpty())
        assertEquals(progressUpdates.last().totalSteps, progressUpdates.last().completedSteps)

        val entriesMap = readAllZipEntries(zipBytesOut.toByteArray())

        // Verify manifest.json and every entry's SHA-256 & byte_size
        val manifestRaw = entriesMap[LifeOsExporter.FILE_MANIFEST_JSON]
        assertNotNull(manifestRaw)
        val manifest = json.decodeFromString<ExportManifest>(
            String(manifestRaw!!, StandardCharsets.UTF_8)
        )
        assertEquals(EventEnvelope.CURRENT_SCHEMA_VERSION, manifest.schemaVersion)
        assertEquals(ExportFormat.FULL_ZIP.name, manifest.format)
        assertTrue(manifest.includeMedia)
        assertEquals(result.manifest, manifest)

        for (manifestEntry in manifest.files) {
            val actualBytes = entriesMap[manifestEntry.path]
            assertNotNull("Missing ZIP entry: ${manifestEntry.path}", actualBytes)
            assertEquals(manifestEntry.byteSize, actualBytes!!.size.toLong())
            assertEquals(manifestEntry.sha256, DayFileWriter.sha256Hex(actualBytes))
        }

        // Verify data_dictionary.md
        val dictText = String(entriesMap[LifeOsExporter.FILE_DATA_DICTIONARY]!!, StandardCharsets.UTF_8)
        assertTrue(dictText.contains("schema_version"))
        assertTrue(dictText.contains("csv/daily_rollups.csv"))
        assertTrue(dictText.contains("events.jsonl"))

        // Verify events.jsonl carries schema_version
        val eventsLines = String(entriesMap[LifeOsExporter.FILE_EVENTS_JSONL]!!, StandardCharsets.UTF_8)
            .trim()
            .lines()
        assertEquals(1, eventsLines.size)
        val decodedEvent = json.decodeFromString<EventEnvelope>(eventsLines[0])
        assertEquals(EventEnvelope.CURRENT_SCHEMA_VERSION, decodedEvent.schemaVersion)
        assertEquals("ev-1", decodedEvent.id)

        // Verify all 4 CSVs carry schema_version and neutralized formulas
        val tasksCsv = String(entriesMap[LifeOsExporter.FILE_TASKS_CSV]!!, StandardCharsets.UTF_8)
        assertTrue(tasksCsv.startsWith("schema_version,id,date,"))
        assertTrue(tasksCsv.contains("\"'=SUM(A1), \"\"Task\"\"\""))

        val journalCsv = String(entriesMap[LifeOsExporter.FILE_JOURNAL_ENTRIES_CSV]!!, StandardCharsets.UTF_8)
        assertTrue(journalCsv.startsWith("schema_version,id,local_date,"))
        assertTrue(journalCsv.contains("\"'+Great day,\nshipped!\""))

        val rollupsCsv = String(entriesMap[LifeOsExporter.FILE_DAILY_ROLLUPS_CSV]!!, StandardCharsets.UTF_8)
        assertTrue(rollupsCsv.startsWith("schema_version,rollup_version,local_date,"))
        assertTrue(rollupsCsv.contains("1,${DailyRollupMetrics.CURRENT_ROLLUP_VERSION},2026-12-09,"))

        val sleepCsv = String(entriesMap[LifeOsExporter.FILE_SLEEP_NIGHTS_CSV]!!, StandardCharsets.UTF_8)
        assertTrue(sleepCsv.startsWith("schema_version,id,night_date,"))

        // Verify decrypted LifeLog/... and media/... bytes
        val mirrorScreenBytes = entriesMap["LifeLog/days/$date/${DayFileWriter.FILE_EVENTS_SCREEN}"]
        assertNotNull(mirrorScreenBytes)
        assertTrue(String(mirrorScreenBytes!!, StandardCharsets.UTF_8).contains("\"id\":\"ev-1\""))

        val exportedMedia = entriesMap["media/$date/photo_091010.webp"]
        assertNotNull(exportedMedia)
        assertArrayEquals(expectedPlainMedia, exportedMedia)

        // Verify includeMedia = false omits media/... entries
        val noMediaOut = ByteArrayOutputStream()
        exporter.export(
            request = ExportRequest(
                format = ExportFormat.FULL_ZIP,
                startDate = date,
                endDate = date,
                includeMedia = false
            ),
            output = noMediaOut,
            dataSource = dataSource,
            appVersion = "0.1.0-alpha01"
        )
        val noMediaEntries = readAllZipEntries(noMediaOut.toByteArray())
        assertFalse(noMediaEntries.keys.any { it.startsWith("media/") || it.contains("/media/") })
        assertTrue(noMediaEntries.keys.any { it.startsWith("LifeLog/days/$date/") })
    }

    @Test
    fun csvBundleAndJsonlEventsFormats_exportExpectedStructures() = runBlocking {
        val date = "2026-12-09"
        val ts = Instant.parse("2026-12-09T09:00:00Z").toEpochMilli()
        val event = EventEnvelope(
            id = "ev-jsonl",
            tsUtc = ts,
            tzOffsetMin = 330,
            localDate = date,
            stream = EventStreams.HEARTBEAT,
            type = "HEARTBEAT",
            payload = buildJsonObject { put("ok", JsonPrimitive(true)) },
            source = "periodic_worker",
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = "0.1.0-alpha01"
        )
        val dataSource = InMemoryExportDataSource(
            events = listOf(event.toEntity(json)),
            rollups = emptyList(),
            tasks = emptyList(),
            sleepNights = emptyList(),
            journalEntries = emptyList(),
            lifeLogRootDir = tempFolder.newFolder("EmptyLifeLog"),
            cipher = NoOpCipher()
        )
        val exporter = LifeOsExporter(json = json)

        // 1. JSONL_EVENTS (no ZIP wrapper)
        val jsonlOut = ByteArrayOutputStream()
        val jsonlResult = exporter.export(
            request = ExportRequest(format = ExportFormat.JSONL_EVENTS),
            output = jsonlOut,
            dataSource = dataSource,
            appVersion = "0.1.0-alpha01"
        )
        assertEquals(1, jsonlResult.totalFiles)
        assertEquals(1L, jsonlResult.totalRowsExported)
        val jsonlText = String(jsonlOut.toByteArray(), StandardCharsets.UTF_8).trim()
        val decoded = json.decodeFromString<EventEnvelope>(jsonlText)
        assertEquals("ev-jsonl", decoded.id)
        assertEquals(EventEnvelope.CURRENT_SCHEMA_VERSION, decoded.schemaVersion)

        // 2. CSV_BUNDLE (ZIP containing data_dictionary.md, 4 CSVs, manifest.json — no events.jsonl)
        val csvZipOut = ByteArrayOutputStream()
        exporter.export(
            request = ExportRequest(format = ExportFormat.CSV_BUNDLE),
            output = csvZipOut,
            dataSource = dataSource,
            appVersion = "0.1.0-alpha01"
        )
        val csvEntries = readAllZipEntries(csvZipOut.toByteArray())
        assertTrue(LifeOsExporter.FILE_MANIFEST_JSON in csvEntries)
        assertTrue(LifeOsExporter.FILE_DATA_DICTIONARY in csvEntries)
        assertTrue(LifeOsExporter.FILE_DAILY_ROLLUPS_CSV in csvEntries)
        assertTrue(LifeOsExporter.FILE_TASKS_CSV in csvEntries)
        assertTrue(LifeOsExporter.FILE_SLEEP_NIGHTS_CSV in csvEntries)
        assertTrue(LifeOsExporter.FILE_JOURNAL_ENTRIES_CSV in csvEntries)
        assertFalse(LifeOsExporter.FILE_EVENTS_JSONL in csvEntries)
    }

    @Test
    fun sixMonthSyntheticExport_streamsFastWithBoundedHeapAndFastRollupTrends() = runBlocking {
        val totalDays = 180
        val eventsPerDay = 50 // 9,000 events
        val tasksPerDay = 3 // 540 tasks
        val startDate = LocalDate.of(2026, 6, 13)
        val baseTs = Instant.parse("2026-06-13T04:00:00Z").toEpochMilli()
        val lifeLogRoot = tempFolder.newFolder("SixMonthLifeLog")

        val dayWriter = DayFileWriter(rootDir = lifeLogRoot, cipher = NoOpCipher(), json = json)
        val allRollups = ArrayList<DailyRollupMetrics>(totalDays)
        for (dayIdx in 0 until totalDays) {
            val localDate = startDate.plusDays(dayIdx.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
            val dayTs = baseTs + dayIdx.toLong() * 86_400_000L
            val metrics = DailyRollupMetrics(
                localDate = localDate,
                computedAtUtc = dayTs + 3_600_000L,
                totalScreenOnMs = (150L + (dayIdx % 60)) * 60_000L,
                totalAppForegroundMs = (130L + (dayIdx % 60)) * 60_000L,
                unlockCount = 25 + (dayIdx % 20),
                screenOnCount = 30 + (dayIdx % 20),
                tasksDone = 2,
                tasksOpen = 1,
                checkInCount = 2,
                avgMood = 3.5 + ((dayIdx % 3) * 0.5),
                avgEnergy = 3.5,
                avgStress = 2.0,
                sleepDurationMs = (7L * 60L + (dayIdx % 90)) * 60_000L,
                sleepConfidence = 0.85f,
                sleepVerified = (dayIdx % 2 == 0)
            )
            allRollups.add(metrics)
            dayWriter.writeDay(
                DaySnapshot(
                    localDate = localDate,
                    rollupJson = json.encodeToString(metrics)
                )
            )
        }

        val syntheticSource = SyntheticSixMonthDataSource(
            startDate = startDate,
            baseTs = baseTs,
            totalDays = totalDays,
            eventsPerDay = eventsPerDay,
            tasksPerDay = tasksPerDay,
            rollups = allRollups,
            lifeLogRootDir = lifeLogRoot,
            json = json
        )

        val outputZipFile = tempFolder.newFile("six_month_export.zip")
        val exporter = LifeOsExporter(json = json, pageSize = 500)

        System.gc()
        val heapBeforeBytes = usedHeapBytes()

        val result = FileOutputStream(outputZipFile).use { fos ->
            exporter.export(
                request = ExportRequest(
                    format = ExportFormat.FULL_ZIP,
                    includeMedia = true
                ),
                output = fos,
                dataSource = syntheticSource,
                appVersion = "0.1.0-alpha01"
            )
        }

        System.gc()
        val heapAfterBytes = usedHeapBytes()
        val heapGrowthMb = ((heapAfterBytes - heapBeforeBytes).coerceAtLeast(0L)) / (1024.0 * 1024.0)

        // 9,000 events + 180 rollups + 540 tasks + 180 sleep nights + 180 journal entries = 10,080 rows
        assertEquals(10_080L, result.totalRowsExported)
        assertTrue("ZIP output should be non-empty", outputZipFile.length() > 10_000L)
        assertTrue(
            "6-month streaming export exceeded 10s budget: ${result.durationMs}ms",
            result.durationMs < 10_000L
        )
        assertTrue(
            "Streaming ZIP export retained excessive heap: ${heapGrowthMb}MB",
            heapGrowthMb < 32.0
        )

        // Verify ZIP structure (7 core entries + 180 LifeLog day rollup mirror files)
        var entryCount = 0
        var hasManifest = false
        ZipInputStream(FileInputStream(outputZipFile)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entryCount++
                if (entry.name == LifeOsExporter.FILE_MANIFEST_JSON) {
                    hasManifest = true
                }
                zis.closeEntry()
            }
        }
        assertTrue(hasManifest)
        assertEquals(totalDays + 7, entryCount)

        // Verify rollup range query & WeeklyTrendsCalculator speed over 6 months of rollups
        val trendStartNanos = System.nanoTime()
        val endDateStr = allRollups.last().localDate
        val window14Start = LocalDate.parse(endDateStr).minusDays(13L).format(DateTimeFormatter.ISO_LOCAL_DATE)
        val prev14Start = LocalDate.parse(endDateStr).minusDays(27L).format(DateTimeFormatter.ISO_LOCAL_DATE)
        val windowSlice = allRollups.filter { it.localDate in prev14Start..endDateStr }
        val (current14, prev14) = windowSlice.partition { it.localDate >= window14Start }
        val trendsReport = WeeklyTrendsCalculator.compute(
            currentWindowRollups = current14,
            previousWindowRollups = prev14,
            windowDays = 14
        )
        val trendElapsedMs = (System.nanoTime() - trendStartNanos) / 1_000_000L

        assertTrue(trendsReport.sleepDuration.hasEnoughData)
        assertTrue(trendsReport.screenTime.hasEnoughData)
        assertTrue(trendsReport.taskCompletion.hasEnoughData)
        assertTrue(
            "Rollup range query + trends calculation took ${trendElapsedMs}ms",
            trendElapsedMs < 250L
        )
    }

    private fun usedHeapBytes(): Long {
        val rt = Runtime.getRuntime()
        return rt.totalMemory() - rt.freeMemory()
    }

    private fun readAllZipEntries(zipBytes: ByteArray): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                result[entry.name] = zis.readBytes()
                zis.closeEntry()
            }
        }
        return result
    }

    private class XorTestCipher(private val keyByte: Int) : StorageCipher {
        override fun encrypt(plainBytes: ByteArray, associatedData: ByteArray): ByteArray =
            xor(plainBytes, associatedData)

        override fun decrypt(cipherBytes: ByteArray, associatedData: ByteArray): ByteArray =
            xor(cipherBytes, associatedData)

        override fun wrapOutputStream(output: OutputStream, associatedData: ByteArray): OutputStream {
            val mask = computeMask(associatedData)
            return object : FilterOutputStream(output) {
                override fun write(b: Int) {
                    out.write(b xor mask)
                }

                override fun write(b: ByteArray, off: Int, len: Int) {
                    val transformed = ByteArray(len)
                    for (i in 0 until len) {
                        transformed[i] = (b[off + i].toInt() xor mask).toByte()
                    }
                    out.write(transformed, 0, len)
                }
            }
        }

        override fun wrapInputStream(input: InputStream, associatedData: ByteArray): InputStream {
            val mask = computeMask(associatedData)
            return object : FilterInputStream(input) {
                override fun read(): Int {
                    val v = `in`.read()
                    return if (v == -1) -1 else (v xor mask)
                }

                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    val count = `in`.read(b, off, len)
                    if (count > 0) {
                        for (i in off until off + count) {
                            b[i] = (b[i].toInt() xor mask).toByte()
                        }
                    }
                    return count
                }
            }
        }

        private fun computeMask(aad: ByteArray): Int {
            var m = keyByte
            for (b in aad) {
                m = m xor (b.toInt() and 0xFF)
            }
            return m and 0xFF
        }

        private fun xor(bytes: ByteArray, aad: ByteArray): ByteArray {
            val mask = computeMask(aad)
            return ByteArray(bytes.size) { i -> (bytes[i].toInt() xor mask).toByte() }
        }
    }

    private class InMemoryExportDataSource(
        private val events: List<EventEntity>,
        private val rollups: List<DailyRollupEntity>,
        private val tasks: List<TaskInstanceEntity>,
        private val sleepNights: List<SleepNightEntity>,
        private val journalEntries: List<JournalEntryEntity>,
        private val lifeLogRootDir: File,
        private val cipher: StorageCipher
    ) : ExportDataSource {

        override suspend fun getEventsPage(
            startDate: String?,
            endDate: String?,
            limit: Int,
            offset: Int
        ): List<EventEntity> = events.pageSlice(limit, offset)

        override suspend fun getDailyRollupsPage(
            startDate: String?,
            endDate: String?,
            limit: Int,
            offset: Int
        ): List<DailyRollupEntity> = rollups.pageSlice(limit, offset)

        override suspend fun getTaskInstancesPage(
            startDate: String?,
            endDate: String?,
            limit: Int,
            offset: Int
        ): List<TaskInstanceEntity> = tasks.pageSlice(limit, offset)

        override suspend fun getSleepNightsPage(
            startDate: String?,
            endDate: String?,
            limit: Int,
            offset: Int
        ): List<SleepNightEntity> = sleepNights.pageSlice(limit, offset)

        override suspend fun getJournalEntriesPage(
            startDate: String?,
            endDate: String?,
            limit: Int,
            offset: Int
        ): List<JournalEntryEntity> = journalEntries.pageSlice(limit, offset)

        override fun listArchiveFiles(
            startDate: String?,
            endDate: String?,
            includeMedia: Boolean
        ): List<ExportFileSource> {
            val rootPath = lifeLogRootDir.toPath().toAbsolutePath().normalize()
            val dayMediaRegex = Regex("""^days/(\d{4}-\d{2}-\d{2})/media/(.+)$""")
            return lifeLogRootDir.walkTopDown()
                .filter { it.isFile && !it.name.startsWith('.') }
                .mapNotNull { file ->
                    val rel = rootPath.relativize(file.toPath().toAbsolutePath().normalize())
                        .toString()
                        .replace('\\', '/')
                    val mediaMatch = dayMediaRegex.matchEntire(rel)
                    if (mediaMatch != null && !includeMedia) {
                        return@mapNotNull null
                    }
                    val archivePath = if (mediaMatch != null) {
                        "media/${mediaMatch.groupValues[1]}/${mediaMatch.groupValues[2]}"
                    } else {
                        "${LifeOsExporter.LIFELOG_DIR_PREFIX}/$rel"
                    }
                    val aad = rel.toByteArray(StandardCharsets.UTF_8)
                    ExportFileSource(
                        archivePath = archivePath,
                        relativeEncryptedPath = rel,
                        openDecryptedStream = {
                            cipher.wrapInputStream(file.inputStream().buffered(), aad)
                        }
                    )
                }
                .sortedBy { it.archivePath }
                .toList()
        }

        private fun <T> List<T>.pageSlice(limit: Int, offset: Int): List<T> {
            if (offset >= size || limit <= 0) return emptyList()
            return subList(offset, minOf(offset + limit, size))
        }
    }

    private class SyntheticSixMonthDataSource(
        private val startDate: LocalDate,
        private val baseTs: Long,
        private val totalDays: Int,
        private val eventsPerDay: Int,
        private val tasksPerDay: Int,
        private val rollups: List<DailyRollupMetrics>,
        private val lifeLogRootDir: File,
        private val json: Json
    ) : ExportDataSource {

        private val totalEvents: Int = totalDays * eventsPerDay
        private val totalTasks: Int = totalDays * tasksPerDay
        private val sharedPayloadJson: String =
            json.encodeToString(buildJsonObject { put("package_name", JsonPrimitive("com.example.synth")) })

        override suspend fun getEventsPage(
            startDate: String?,
            endDate: String?,
            limit: Int,
            offset: Int
        ): List<EventEntity> {
            if (offset >= totalEvents) return emptyList()
            val end = minOf(offset + limit, totalEvents)
            val result = ArrayList<EventEntity>(end - offset)
            for (idx in offset until end) {
                val dayIdx = idx / eventsPerDay
                val evIdx = idx % eventsPerDay
                val localDate = this.startDate.plusDays(dayIdx.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
                val dayTs = baseTs + dayIdx.toLong() * 86_400_000L
                result.add(
                    EventEntity(
                        id = "synth-$dayIdx-$evIdx",
                        tsUtc = dayTs + evIdx.toLong() * 60_000L,
                        tzOffsetMin = 330,
                        localDate = localDate,
                        stream = EventStreams.SCREEN,
                        type = if (evIdx % 2 == 0) "SCREEN_INTERACTIVE" else "SCREEN_NON_INTERACTIVE",
                        payload = sharedPayloadJson,
                        source = "synthetic",
                        schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                        appVersion = "0.1.0-alpha01"
                    )
                )
            }
            return result
        }

        override suspend fun getDailyRollupsPage(
            startDate: String?,
            endDate: String?,
            limit: Int,
            offset: Int
        ): List<DailyRollupEntity> {
            if (offset >= rollups.size) return emptyList()
            val end = minOf(offset + limit, rollups.size)
            return rollups.subList(offset, end).map { metrics ->
                DailyRollupEntity(
                    localDate = metrics.localDate,
                    metrics = json.encodeToString(metrics),
                    rollupVersion = DailyRollupMetrics.CURRENT_ROLLUP_VERSION
                )
            }
        }

        override suspend fun getTaskInstancesPage(
            startDate: String?,
            endDate: String?,
            limit: Int,
            offset: Int
        ): List<TaskInstanceEntity> {
            if (offset >= totalTasks) return emptyList()
            val end = minOf(offset + limit, totalTasks)
            val result = ArrayList<TaskInstanceEntity>(end - offset)
            for (idx in offset until end) {
                val dayIdx = idx / tasksPerDay
                val taskIdx = idx % tasksPerDay
                val localDate = this.startDate.plusDays(dayIdx.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
                result.add(
                    TaskInstanceEntity(
                        id = (idx + 1).toLong(),
                        date = localDate,
                        templateId = (taskIdx + 1).toLong(),
                        title = "Daily Habit ${taskIdx + 1}",
                        status = if (taskIdx < tasksPerDay - 1) TaskStatus.DONE else TaskStatus.OPEN,
                        originDate = localDate
                    )
                )
            }
            return result
        }

        override suspend fun getSleepNightsPage(
            startDate: String?,
            endDate: String?,
            limit: Int,
            offset: Int
        ): List<SleepNightEntity> {
            if (offset >= totalDays) return emptyList()
            val end = minOf(offset + limit, totalDays)
            val result = ArrayList<SleepNightEntity>(end - offset)
            for (dayIdx in offset until end) {
                val localDate = this.startDate.plusDays(dayIdx.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
                val wakeTs = baseTs + dayIdx.toLong() * 86_400_000L + 3 * 3_600_000L
                val bedTs = wakeTs - 7 * 3_600_000L
                result.add(
                    SleepNightEntity(
                        id = (dayIdx + 1).toLong(),
                        nightDate = localDate,
                        bedTs = bedTs,
                        wakeTs = wakeTs,
                        source = "auto",
                        confidence = 0.85f,
                        verified = (dayIdx % 2 == 0),
                        awakenings = 1,
                        nap = false,
                        engineVersion = 1
                    )
                )
            }
            return result
        }

        override suspend fun getJournalEntriesPage(
            startDate: String?,
            endDate: String?,
            limit: Int,
            offset: Int
        ): List<JournalEntryEntity> {
            if (offset >= totalDays) return emptyList()
            val end = minOf(offset + limit, totalDays)
            val result = ArrayList<JournalEntryEntity>(end - offset)
            for (dayIdx in offset until end) {
                val localDate = this.startDate.plusDays(dayIdx.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
                result.add(
                    JournalEntryEntity(
                        id = (dayIdx + 1).toLong(),
                        localDate = localDate,
                        answers = """{"1":{"question_text":"Win","answer":"Day $dayIdx"}}""",
                        freeText = "Synthetic journal note for $localDate",
                        mood = 4
                    )
                )
            }
            return result
        }

        override fun listArchiveFiles(
            startDate: String?,
            endDate: String?,
            includeMedia: Boolean
        ): List<ExportFileSource> {
            val rootPath = lifeLogRootDir.toPath().toAbsolutePath().normalize()
            return lifeLogRootDir.walkTopDown()
                .filter { it.isFile && !it.name.startsWith('.') }
                .map { file ->
                    val rel = rootPath.relativize(file.toPath().toAbsolutePath().normalize())
                        .toString()
                        .replace('\\', '/')
                    ExportFileSource(
                        archivePath = "${LifeOsExporter.LIFELOG_DIR_PREFIX}/$rel",
                        relativeEncryptedPath = rel,
                        openDecryptedStream = { file.inputStream().buffered() }
                    )
                }
                .sortedBy { it.archivePath }
                .toList()
        }
    }
}
