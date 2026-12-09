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
import app.lifeos.core.rollups.DomainVisitSummary
import app.lifeos.core.tasks.TaskStatus
import app.lifeos.security.KeyEnvelopeCrypto
import app.lifeos.security.StorageCipher
import app.lifeos.security.TinkStorageCipher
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
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ExportImportRoundTripTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json: Json = EventEnvelope.DefaultJson

    @Test
    fun roundTrip_replaceAllAndMergeSkipExisting_preservesAllTablesFormulasAndEncryptedFiles() = runBlocking {
        val cipher = XorTestCipher(0x3C)
        val fixture = buildFixtureArchive(cipher)

        // 1. REPLACE_ALL: pre-existing local records must be cleared and replaced with exported records
        val replaceTarget = InMemoryImportTarget(cipher = cipher, mode = ImportMode.REPLACE_ALL)
        replaceTarget.seedPreExistingRecord()

        val importer = LifeOsImporter(json = json, batchSize = 2)
        val replaceResult = importer.importZip(
            openZipStream = { ByteArrayInputStream(fixture.zipBytes) },
            mode = ImportMode.REPLACE_ALL,
            target = replaceTarget
        )

        assertTrue("Expected REPLACE_ALL import to succeed: ${replaceResult.errors}", replaceResult.success)
        assertTrue(replaceResult.errors.isEmpty())
        assertEquals(1, replaceTarget.clearAllCallCount)
        assertEquals(2L, replaceResult.importedEvents)
        assertEquals(1L, replaceResult.importedRollups)
        assertEquals(2L, replaceResult.importedTasks)
        assertEquals(1L, replaceResult.importedSleepNights)
        assertEquals(1L, replaceResult.importedJournalEntries)
        assertTrue(replaceResult.restoredFiles >= 2)

        // Verify exact record equality across every table
        assertEquals(fixture.events.map { it.id }.toSet(), replaceTarget.events.keys)
        assertEquals(fixture.rollups.first().localDate, replaceTarget.rollups.values.single().localDate)
        val restoredRollupMetrics = json.decodeFromString<DailyRollupMetrics>(
            replaceTarget.rollups.values.single().metrics
        )
        assertEquals(fixture.rollupMetrics.totalAppForegroundMs, restoredRollupMetrics.totalAppForegroundMs)
        assertEquals(fixture.rollupMetrics.unlockCount, restoredRollupMetrics.unlockCount)
        assertEquals(fixture.rollupMetrics.topApps, restoredRollupMetrics.topApps)
        assertEquals(fixture.rollupMetrics.sleepDurationMs, restoredRollupMetrics.sleepDurationMs)
        assertEquals(fixture.rollupMetrics.webVisitCount, restoredRollupMetrics.webVisitCount)
        assertEquals(fixture.rollupMetrics.webUnavailableCount, restoredRollupMetrics.webUnavailableCount)
        assertEquals(fixture.rollupMetrics.topDomains, restoredRollupMetrics.topDomains)
        assertEquals(fixture.rollupMetrics.notificationCount, restoredRollupMetrics.notificationCount)
        assertEquals(fixture.rollupMetrics.stepCount, restoredRollupMetrics.stepCount)

        // Verify formula-like title "=SUM(A1)" and quoted multiline journal text round-tripped verbatim
        val restoredFormulaTask = replaceTarget.tasks[1L]
        assertNotNull(restoredFormulaTask)
        assertEquals("=SUM(A1)", restoredFormulaTask!!.title)
        assertEquals(TaskStatus.DONE, restoredFormulaTask.status)

        val restoredJournal = replaceTarget.journalEntries[fixture.date]
        assertNotNull(restoredJournal)
        assertEquals("+Note,\n\"quoted\" line2", restoredJournal!!.freeText)
        assertEquals(5, restoredJournal.mood)

        val restoredSleep = replaceTarget.sleepNights[2L]
        assertNotNull(restoredSleep)
        assertEquals(fixture.sleepNights.first(), restoredSleep)

        // Verify encrypted LifeLog/ mirror file and media/ attachment were re-encrypted and decrypt cleanly
        val mediaKey = "days/${fixture.date}/media/photo_091010.webp"
        val storedEncryptedMedia = replaceTarget.encryptedFiles[mediaKey]
        assertNotNull("Expected restored media at $mediaKey", storedEncryptedMedia)
        val decryptedMedia = cipher.decrypt(
            storedEncryptedMedia!!,
            mediaKey.toByteArray(StandardCharsets.UTF_8)
        )
        assertArrayEquals(fixture.expectedMediaPlainBytes, decryptedMedia)

        val screenMirrorKey = "days/${fixture.date}/${DayFileWriter.FILE_EVENTS_SCREEN}"
        val storedEncryptedScreen = replaceTarget.encryptedFiles[screenMirrorKey]
        assertNotNull("Expected restored mirror at $screenMirrorKey", storedEncryptedScreen)
        val decryptedScreenText = String(
            cipher.decrypt(storedEncryptedScreen!!, screenMirrorKey.toByteArray(StandardCharsets.UTF_8)),
            StandardCharsets.UTF_8
        )
        assertTrue(decryptedScreenText.contains("\"id\":\"ev-1\""))

        // 2. MERGE_SKIP_EXISTING: pre-existing records must NOT be cleared or overwritten
        val mergeTarget = InMemoryImportTarget(cipher = cipher, mode = ImportMode.MERGE_SKIP_EXISTING)
        mergeTarget.seedPreExistingRecord()
        // Pre-seed a conflicting journal entry on the same date to verify it is preserved
        mergeTarget.journalEntries[fixture.date] = JournalEntryEntity(
            id = 999L,
            localDate = fixture.date,
            answers = "{}",
            freeText = "Keep local journal",
            mood = 3
        )

        val mergeResult = importer.importZip(
            openZipStream = { ByteArrayInputStream(fixture.zipBytes) },
            mode = ImportMode.MERGE_SKIP_EXISTING,
            target = mergeTarget
        )

        assertTrue("Expected MERGE_SKIP_EXISTING import to succeed", mergeResult.success)
        assertEquals(0, mergeTarget.clearAllCallCount)
        assertTrue("Pre-existing event should still be present", "pre-existing-ev" in mergeTarget.events)
        assertTrue("Imported event should be merged", "ev-1" in mergeTarget.events)
        assertEquals("Keep local journal", mergeTarget.journalEntries[fixture.date]?.freeText)
    }

    @Test
    fun missingArchiveFileListedInManifest_failsWithMissingArchiveFileWithoutMutatingTarget() = runBlocking {
        val cipher = XorTestCipher(0x11)
        val fixture = buildFixtureArchive(cipher)
        val missingPath = "media/${fixture.date}/missing.webp"

        // Inject a missing file entry into manifest.json while keeping all other ZIP entries intact
        val modifiedZip = rewriteZipArchive(fixture.zipBytes) { entries ->
            val manifestBytes = entries[LifeOsExporter.FILE_MANIFEST_JSON]!!
            val manifest = json.decodeFromString<ExportManifest>(
                String(manifestBytes, StandardCharsets.UTF_8)
            )
            val augmentedManifest = manifest.copy(
                files = manifest.files + ExportManifestEntry(
                    path = missingPath,
                    sha256 = "0".repeat(64),
                    byteSize = 128L,
                    rowCount = null
                )
            )
            entries[LifeOsExporter.FILE_MANIFEST_JSON] =
                json.encodeToString(augmentedManifest).toByteArray(StandardCharsets.UTF_8)
        }

        val target = InMemoryImportTarget(cipher = cipher, mode = ImportMode.REPLACE_ALL)
        target.seedPreExistingRecord()

        val result = LifeOsImporter(json = json).importZip(
            openZipStream = { ByteArrayInputStream(modifiedZip) },
            mode = ImportMode.REPLACE_ALL,
            target = target
        )

        assertFalse(result.success)
        val missingFailure = result.errors.firstOrNull {
            it.code == ImportErrorCode.MISSING_ARCHIVE_FILE && it.filePath == missingPath
        }
        assertNotNull(
            "Expected MISSING_ARCHIVE_FILE for $missingPath, got ${result.errors}",
            missingFailure
        )
        assertEquals(0, target.clearAllCallCount)
        assertEquals(0, target.mutationCount)
        assertTrue("Pre-existing data must remain untouched", "pre-existing-ev" in target.events)
    }

    @Test
    fun corruptedEntryBytes_failsWithChecksumMismatchWithoutMutatingTarget() = runBlocking {
        val cipher = XorTestCipher(0x22)
        val fixture = buildFixtureArchive(cipher)

        val corruptedZip = rewriteZipArchive(fixture.zipBytes) { entries ->
            val original = entries[LifeOsExporter.FILE_EVENTS_JSONL]!!
            val tampered = original.copyOf()
            tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
            entries[LifeOsExporter.FILE_EVENTS_JSONL] = tampered
        }

        val target = InMemoryImportTarget(cipher = cipher, mode = ImportMode.REPLACE_ALL)
        target.seedPreExistingRecord()

        val result = LifeOsImporter(json = json).importZip(
            openZipStream = { ByteArrayInputStream(corruptedZip) },
            mode = ImportMode.REPLACE_ALL,
            target = target
        )

        assertFalse(result.success)
        val checksumFailure = result.errors.firstOrNull {
            it.code == ImportErrorCode.CHECKSUM_MISMATCH &&
                it.filePath == LifeOsExporter.FILE_EVENTS_JSONL
        }
        assertNotNull("Expected CHECKSUM_MISMATCH, got ${result.errors}", checksumFailure)
        assertEquals(0, target.clearAllCallCount)
        assertEquals(0, target.mutationCount)
    }

    @Test
    fun missingManifestJson_failsWithMissingManifestWithoutMutatingTarget() = runBlocking {
        val cipher = XorTestCipher(0x33)
        val fixture = buildFixtureArchive(cipher)

        val noManifestZip = rewriteZipArchive(fixture.zipBytes) { entries ->
            entries.remove(LifeOsExporter.FILE_MANIFEST_JSON)
        }

        val target = InMemoryImportTarget(cipher = cipher, mode = ImportMode.REPLACE_ALL)
        target.seedPreExistingRecord()

        val result = LifeOsImporter(json = json).importZip(
            openZipStream = { ByteArrayInputStream(noManifestZip) },
            mode = ImportMode.REPLACE_ALL,
            target = target
        )

        assertFalse(result.success)
        assertTrue(
            "Expected MISSING_MANIFEST, got ${result.errors}",
            result.errors.any { it.code == ImportErrorCode.MISSING_MANIFEST }
        )
        assertEquals(0, target.clearAllCallCount)
        assertEquals(0, target.mutationCount)
    }

    private data class ExportFixture(
        val date: String,
        val events: List<EventEntity>,
        val rollups: List<DailyRollupEntity>,
        val rollupMetrics: DailyRollupMetrics,
        val tasks: List<TaskInstanceEntity>,
        val sleepNights: List<SleepNightEntity>,
        val journalEntries: List<JournalEntryEntity>,
        val expectedMediaPlainBytes: ByteArray,
        val zipBytes: ByteArray
    )

    private suspend fun buildFixtureArchive(cipher: StorageCipher): ExportFixture {
        val date = "2026-12-09"
        val ts = Instant.parse("2026-12-09T08:00:00Z").toEpochMilli()
        val lifeLogRoot = tempFolder.newFolder("LifeLog_${System.nanoTime()}")

        val ev1 = EventEnvelope(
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
        val ev2 = EventEnvelope(
            id = "ev-2",
            tsUtc = ts + 30_000L,
            tzOffsetMin = 330,
            localDate = date,
            stream = EventStreams.CHECKIN,
            type = "state_checkin",
            payload = buildJsonObject {
                put("mood", JsonPrimitive(5))
                put("energy", JsonPrimitive(4))
            },
            source = "user",
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = "0.1.0-alpha01"
        )
        val eventEntities = listOf(ev1.toEntity(json), ev2.toEntity(json))

        val rollupMetrics = DailyRollupMetrics(
            localDate = date,
            computedAtUtc = ts + 60_000L,
            totalScreenOnMs = 3_600_000L,
            totalAppForegroundMs = 3_000_000L,
            unlockCount = 19,
            screenOnCount = 24,
            topApps = listOf(AppUsageSummary("com.example.notes", 1_500_000L, 4)),
            tasksDone = 1,
            tasksOpen = 1,
            checkInCount = 1,
            avgMood = 5.0,
            avgEnergy = 4.0,
            avgStress = 2.0,
            sleepBedTs = ts - 8 * 3_600_000L,
            sleepWakeTs = ts,
            sleepDurationMs = 8 * 3_600_000L,
            sleepConfidence = 0.91f,
            sleepVerified = true,
            webVisitCount = 4,
            webUnavailableCount = 1,
            topDomains = listOf(
                DomainVisitSummary("kotlinlang.org", 3),
                DomainVisitSummary("github.com", 1)
            ),
            notificationCount = 12,
            stepCount = 4_250
        )
        val rollupEntity = DailyRollupEntity(
            localDate = date,
            metrics = json.encodeToString(rollupMetrics),
            rollupVersion = DailyRollupMetrics.CURRENT_ROLLUP_VERSION
        )

        val tasks = listOf(
            TaskInstanceEntity(
                id = 1L,
                date = date,
                templateId = 10L,
                title = "=SUM(A1)",
                status = TaskStatus.DONE,
                completedTs = ts + 1_000L,
                originDate = date,
                daysOverdue = 0,
                carryOver = false,
                isExtra = false
            ),
            TaskInstanceEntity(
                id = 2L,
                date = date,
                templateId = null,
                title = "Read 20 pages",
                status = TaskStatus.OPEN,
                completedTs = null,
                originDate = "2026-12-08",
                daysOverdue = 1,
                carryOver = true,
                isExtra = true
            )
        )

        val sleepNights = listOf(
            SleepNightEntity(
                id = 2L,
                nightDate = date,
                bedTs = ts - 8 * 3_600_000L,
                wakeTs = ts,
                source = "auto",
                confidence = 0.91f,
                verified = true,
                awakenings = 1,
                nap = false,
                engineVersion = 1
            )
        )

        val journalEntries = listOf(
            JournalEntryEntity(
                id = 3L,
                localDate = date,
                answers = """{"1":{"question_text":"Win","answer":"Round-trip works"}}""",
                freeText = "+Note,\n\"quoted\" line2",
                mood = 5
            )
        )

        // Write encrypted day mirror & encrypted media file
        val dayWriter = DayFileWriter(rootDir = lifeLogRoot, cipher = cipher, json = json)
        dayWriter.writeDay(
            DaySnapshot(
                localDate = date,
                events = listOf(ev1, ev2),
                rollupJson = rollupEntity.metrics
            )
        )
        val mediaRelPath = "days/$date/media/photo_091010.webp"
        val mediaFile = File(lifeLogRoot, mediaRelPath)
        mediaFile.parentFile?.mkdirs()
        val expectedMediaPlain = "WEBP_PLAINTEXT_SAMPLE_PAYLOAD_987654321".toByteArray(StandardCharsets.UTF_8)
        mediaFile.writeBytes(
            cipher.encrypt(expectedMediaPlain, mediaRelPath.toByteArray(StandardCharsets.UTF_8))
        )

        val dataSource = FixtureExportDataSource(
            events = eventEntities,
            rollups = listOf(rollupEntity),
            tasks = tasks,
            sleepNights = sleepNights,
            journalEntries = journalEntries,
            lifeLogRootDir = lifeLogRoot,
            cipher = cipher
        )

        val zipOut = ByteArrayOutputStream()
        LifeOsExporter(json = json, pageSize = 2).export(
            request = ExportRequest(
                format = ExportFormat.FULL_ZIP,
                includeMedia = true
            ),
            output = zipOut,
            dataSource = dataSource,
            appVersion = "0.1.0-alpha01",
            exportedAtMs = ts + 120_000L
        )

        return ExportFixture(
            date = date,
            events = eventEntities,
            rollups = listOf(rollupEntity),
            rollupMetrics = rollupMetrics,
            tasks = tasks,
            sleepNights = sleepNights,
            journalEntries = journalEntries,
            expectedMediaPlainBytes = expectedMediaPlain,
            zipBytes = zipOut.toByteArray()
        )
    }

    private fun rewriteZipArchive(
        originalZipBytes: ByteArray,
        mutateEntries: (LinkedHashMap<String, ByteArray>) -> Unit
    ): ByteArray {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(originalZipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries[entry.name] = zis.readBytes()
                zis.closeEntry()
            }
        }
        mutateEntries(entries)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((name, bytes) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private class InMemoryImportTarget(
        private val cipher: StorageCipher,
        private val mode: ImportMode
    ) : ImportTarget {
        var clearAllCallCount: Int = 0
        var mutationCount: Int = 0

        val events = LinkedHashMap<String, EventEntity>()
        val rollups = LinkedHashMap<String, DailyRollupEntity>()
        val tasks = LinkedHashMap<Long, TaskInstanceEntity>()
        val sleepNights = LinkedHashMap<Long, SleepNightEntity>()
        val journalEntries = LinkedHashMap<String, JournalEntryEntity>()
        val encryptedFiles = LinkedHashMap<String, ByteArray>()

        fun seedPreExistingRecord() {
            events["pre-existing-ev"] = EventEntity(
                id = "pre-existing-ev",
                tsUtc = 1_700_000_000_000L,
                tzOffsetMin = 330,
                localDate = "2026-01-01",
                stream = EventStreams.HEARTBEAT,
                type = "HEARTBEAT",
                payload = "{}",
                source = "local",
                schemaVersion = 1,
                appVersion = "0.1.0-alpha01"
            )
        }

        override suspend fun clearAllForReplace() {
            clearAllCallCount++
            mutationCount++
            events.clear()
            rollups.clear()
            tasks.clear()
            sleepNights.clear()
            journalEntries.clear()
            encryptedFiles.clear()
        }

        override suspend fun insertEvents(events: List<EventEntity>) {
            mutationCount++
            for (e in events) {
                if (mode == ImportMode.MERGE_SKIP_EXISTING && e.id in this.events) continue
                this.events[e.id] = e
            }
        }

        override suspend fun upsertRollups(rollups: List<DailyRollupEntity>) {
            mutationCount++
            for (r in rollups) {
                if (mode == ImportMode.MERGE_SKIP_EXISTING && r.localDate in this.rollups) continue
                this.rollups[r.localDate] = r
            }
        }

        override suspend fun upsertTaskInstances(tasks: List<TaskInstanceEntity>) {
            mutationCount++
            for (t in tasks) {
                if (mode == ImportMode.MERGE_SKIP_EXISTING && t.id in this.tasks) continue
                this.tasks[t.id] = t
            }
        }

        override suspend fun upsertSleepNights(nights: List<SleepNightEntity>) {
            mutationCount++
            for (n in nights) {
                if (mode == ImportMode.MERGE_SKIP_EXISTING && n.id in this.sleepNights) continue
                this.sleepNights[n.id] = n
            }
        }

        override suspend fun upsertJournalEntries(entries: List<JournalEntryEntity>) {
            mutationCount++
            for (j in entries) {
                if (mode == ImportMode.MERGE_SKIP_EXISTING && j.localDate in this.journalEntries) continue
                this.journalEntries[j.localDate] = j
            }
        }

        override suspend fun writeEncryptedMirrorOrMedia(
            relativeEncryptedPath: String,
            input: InputStream
        ) {
            mutationCount++
            if (mode == ImportMode.MERGE_SKIP_EXISTING && relativeEncryptedPath in encryptedFiles) {
                input.readBytes()
                return
            }
            val aad = relativeEncryptedPath.toByteArray(StandardCharsets.UTF_8)
            val baos = ByteArrayOutputStream()
            cipher.wrapOutputStream(baos, aad).use { cipherOut ->
                input.copyTo(cipherOut)
                cipherOut.flush()
            }
            encryptedFiles[relativeEncryptedPath] = baos.toByteArray()
        }
    }

    private class FixtureExportDataSource(
        private val events: List<EventEntity>,
        private val rollups: List<DailyRollupEntity>,
        private val tasks: List<TaskInstanceEntity>,
        private val sleepNights: List<SleepNightEntity>,
        private val journalEntries: List<JournalEntryEntity>,
        private val lifeLogRootDir: File,
        private val cipher: StorageCipher
    ) : ExportDataSource {

        override suspend fun getEventsPage(startDate: String?, endDate: String?, limit: Int, offset: Int) =
            events.slicePage(limit, offset)

        override suspend fun getDailyRollupsPage(startDate: String?, endDate: String?, limit: Int, offset: Int) =
            rollups.slicePage(limit, offset)

        override suspend fun getTaskInstancesPage(startDate: String?, endDate: String?, limit: Int, offset: Int) =
            tasks.slicePage(limit, offset)

        override suspend fun getSleepNightsPage(startDate: String?, endDate: String?, limit: Int, offset: Int) =
            sleepNights.slicePage(limit, offset)

        override suspend fun getJournalEntriesPage(startDate: String?, endDate: String?, limit: Int, offset: Int) =
            journalEntries.slicePage(limit, offset)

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
                    if (mediaMatch != null && !includeMedia) return@mapNotNull null
                    val archivePath = if (mediaMatch != null) {
                        "media/${mediaMatch.groupValues[1]}/${mediaMatch.groupValues[2]}"
                    } else {
                        "${LifeOsExporter.LIFELOG_DIR_PREFIX}/$rel"
                    }
                    val aad = rel.toByteArray(StandardCharsets.UTF_8)
                    ExportFileSource(
                        archivePath = archivePath,
                        relativeEncryptedPath = rel,
                        openDecryptedStream = { cipher.wrapInputStream(file.inputStream().buffered(), aad) }
                    )
                }
                .sortedBy { it.archivePath }
                .toList()
        }

        private fun <T> List<T>.slicePage(limit: Int, offset: Int): List<T> {
            if (offset >= size || limit <= 0) return emptyList()
            return subList(offset, minOf(offset + limit, size))
        }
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

    @Test
    fun encryptedFullZipExport_skipsMetaFiles_andImporterRejectsMetaOverwrite() = runBlocking {
        val keysetBytes = KeyEnvelopeCrypto.generateStreamingAeadKeysetBytes()
        val tinkCipher = TinkStorageCipher(KeyEnvelopeCrypto.parseStreamingAeadKeyset(keysetBytes))

        val lifeLogRoot = tempFolder.newFolder("LifeLog")
        val metaDir = File(lifeLogRoot, "_meta").apply { mkdirs() }
        // Plaintext/non-DEK files in _meta/ would crash TinkStorageCipher if read as day files
        File(metaDir, "encryption_meta.json").writeText("""{"migration_state":"ENCRYPTED"}""", StandardCharsets.UTF_8)
        File(metaDir, "dek_keyset.enc").writeText("""{"ciphertext_b64":"not-tink-streaming"}""", StandardCharsets.UTF_8)
        File(metaDir, "mk_passphrase.enc").writeText("""{"kdf":"scrypt"}""", StandardCharsets.UTF_8)

        val date = "2026-12-09"
        val dayWriter = DayFileWriter(rootDir = lifeLogRoot, cipher = tinkCipher, json = json)
        dayWriter.writeDay(
            DaySnapshot(
                localDate = date,
                tasksJson = """{"schema_version":1,"local_date":"$date","tasks":[]}"""
            )
        )
        val mediaRelPath = "days/$date/media/photo_120000_abcd1234.webp"
        val mediaFile = File(lifeLogRoot, mediaRelPath).apply { parentFile?.mkdirs() }
        val plainMedia = "fake-webp-bytes".toByteArray(StandardCharsets.UTF_8)
        mediaFile.writeBytes(tinkCipher.encrypt(plainMedia, mediaRelPath.toByteArray(StandardCharsets.UTF_8)))

        val archiveFiles = ExportRepository.collectArchiveFiles(
            rootDir = lifeLogRoot,
            storageCipher = tinkCipher,
            startDate = null,
            endDate = null,
            includeMedia = true
        )

        assertTrue(archiveFiles.none { it.relativeEncryptedPath.startsWith("_meta") })
        assertEquals(
            setOf("LifeLog/days/$date/tasks.json", "media/$date/photo_120000_abcd1234.webp"),
            archiveFiles.map { it.archivePath }.toSet()
        )

        val dataSource = object : ExportDataSource {
            override suspend fun getEventsPage(startDate: String?, endDate: String?, limit: Int, offset: Int) = emptyList<EventEntity>()
            override suspend fun getDailyRollupsPage(startDate: String?, endDate: String?, limit: Int, offset: Int) = emptyList<DailyRollupEntity>()
            override suspend fun getTaskInstancesPage(startDate: String?, endDate: String?, limit: Int, offset: Int) = emptyList<TaskInstanceEntity>()
            override suspend fun getSleepNightsPage(startDate: String?, endDate: String?, limit: Int, offset: Int) = emptyList<SleepNightEntity>()
            override suspend fun getJournalEntriesPage(startDate: String?, endDate: String?, limit: Int, offset: Int) = emptyList<JournalEntryEntity>()
            override fun listArchiveFiles(startDate: String?, endDate: String?, includeMedia: Boolean) = archiveFiles
        }

        val zipOut = ByteArrayOutputStream()
        val exportResult = LifeOsExporter(json = json).export(
            request = ExportRequest(format = ExportFormat.FULL_ZIP, includeMedia = true),
            output = zipOut,
            dataSource = dataSource,
            appVersion = "0.1.0-alpha01",
            exportedAtMs = 1_765_320_000_000L
        )

        val exportedPaths = exportResult.manifest.files.map { it.path }.toSet()
        assertTrue(LifeOsExporter.FILE_DATA_DICTIONARY in exportedPaths)
        assertTrue("LifeLog/days/$date/tasks.json" in exportedPaths)
        assertTrue("media/$date/photo_120000_abcd1234.webp" in exportedPaths)
        assertFalse(exportedPaths.any { it.contains("_meta") })

        // Verify importer rejects _meta/ paths directly and during ZIP import
        val importer = LifeOsImporter(json = json)
        assertEquals(null, importer.mapArchivePathToEncryptedRelativePath("LifeLog/_meta/encryption_meta.json"))
        assertEquals(null, importer.mapArchivePathToEncryptedRelativePath("LifeLog/_meta/dek_keyset.enc"))

        val maliciousPayload = """{"migration_state":"UNENCRYPTED"}""".toByteArray(StandardCharsets.UTF_8)
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(maliciousPayload)
            .joinToString("") { "%02x".format(it) }
        val maliciousManifest = ExportManifest(
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = "0.1.0-alpha01",
            exportedAtMs = 1_765_320_000_000L,
            format = ExportFormat.FULL_ZIP.name,
            includeMedia = false,
            files = listOf(
                ExportManifestEntry(
                    path = "LifeLog/_meta/encryption_meta.json",
                    sha256 = digest,
                    byteSize = maliciousPayload.size.toLong()
                )
            )
        )
        val craftedZip = ByteArrayOutputStream()
        ZipOutputStream(craftedZip).use { zos ->
            zos.putNextEntry(ZipEntry("LifeLog/_meta/encryption_meta.json"))
            zos.write(maliciousPayload)
            zos.closeEntry()
            zos.putNextEntry(ZipEntry(LifeOsExporter.FILE_MANIFEST_JSON))
            zos.write(json.encodeToString(maliciousManifest).toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }

        val target = InMemoryImportTarget(cipher = tinkCipher, mode = ImportMode.MERGE_SKIP_EXISTING)
        val importResult = importer.importZip(
            openZipStream = { ByteArrayInputStream(craftedZip.toByteArray()) },
            mode = ImportMode.MERGE_SKIP_EXISTING,
            target = target
        )
        assertTrue(importResult.success)
        assertEquals(0, importResult.restoredFiles)
        assertFalse(target.encryptedFiles.keys.any { it.startsWith("_meta") })
    }
}
