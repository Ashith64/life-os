package app.lifeos.export

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lifeos.core.db.entity.DailyRollupEntity
import app.lifeos.core.db.entity.EventEntity
import app.lifeos.core.db.entity.JournalEntryEntity
import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.rollups.DailyRollupMetrics
import app.lifeos.core.tasks.TaskStatus
import app.lifeos.security.NoOpCipher
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * On-device ART smoke test proving [LifeOsExporter] and [LifeOsImporter] pass DEX verification
 * and execute a full streaming ZIP export + import round-trip on the target Android runtime.
 */
@RunWith(AndroidJUnit4::class)
class ExportImportDeviceSmokeTest {

    private val json: Json = EventEnvelope.DefaultJson

    @Test
    fun exporterAndImporter_passArtVerificationAndCompleteRoundTripOnDevice() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scratchDir = File(context.cacheDir, "export_smoke_${System.nanoTime()}").apply {
            mkdirs()
        }

        try {
            val date = "2026-12-09"
            val ts = Instant.parse("2026-12-09T09:00:00Z").toEpochMilli()
            val cipher = NoOpCipher()

            val event = EventEnvelope(
                id = "art-smoke-ev-1",
                tsUtc = ts,
                tzOffsetMin = 330,
                localDate = date,
                stream = EventStreams.SCREEN,
                type = "SCREEN_INTERACTIVE",
                payload = buildJsonObject { put("package_name", JsonPrimitive("android")) },
                source = "usage_stats",
                schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                appVersion = "0.1.0-alpha01"
            ).toEntity(json)

            val rollupMetrics = DailyRollupMetrics(
                localDate = date,
                computedAtUtc = ts + 10_000L,
                totalScreenOnMs = 1_800_000L,
                totalAppForegroundMs = 1_500_000L,
                unlockCount = 12,
                screenOnCount = 15,
                tasksDone = 1,
                sleepDurationMs = 7 * 3_600_000L,
                sleepVerified = true
            )
            val rollup = DailyRollupEntity(
                localDate = date,
                metrics = json.encodeToString(rollupMetrics),
                rollupVersion = DailyRollupMetrics.CURRENT_ROLLUP_VERSION
            )

            val task = TaskInstanceEntity(
                id = 1L,
                date = date,
                templateId = 1L,
                title = "=SUM(A1) Smoke Task",
                status = TaskStatus.DONE,
                completedTs = ts + 5_000L,
                originDate = date
            )

            val sleepNight = SleepNightEntity(
                id = 1L,
                nightDate = date,
                bedTs = ts - 7 * 3_600_000L,
                wakeTs = ts,
                source = "auto",
                confidence = 0.90f,
                verified = true,
                awakenings = 0,
                nap = false,
                engineVersion = 1
            )

            val journalEntry = JournalEntryEntity(
                id = 1L,
                localDate = date,
                answers = """{"1":{"question_text":"Focus","answer":"ART verification"}}""",
                freeText = "Verified on Samsung M35",
                mood = 5
            )

            val sampleMediaBytes = "ANDROID_ART_MEDIA_SAMPLE".toByteArray(StandardCharsets.UTF_8)
            val dataSource = object : ExportDataSource {
                override suspend fun getEventsPage(
                    startDate: String?,
                    endDate: String?,
                    limit: Int,
                    offset: Int
                ): List<EventEntity> = if (offset == 0) listOf(event) else emptyList()

                override suspend fun getDailyRollupsPage(
                    startDate: String?,
                    endDate: String?,
                    limit: Int,
                    offset: Int
                ): List<DailyRollupEntity> = if (offset == 0) listOf(rollup) else emptyList()

                override suspend fun getTaskInstancesPage(
                    startDate: String?,
                    endDate: String?,
                    limit: Int,
                    offset: Int
                ): List<TaskInstanceEntity> = if (offset == 0) listOf(task) else emptyList()

                override suspend fun getSleepNightsPage(
                    startDate: String?,
                    endDate: String?,
                    limit: Int,
                    offset: Int
                ): List<SleepNightEntity> = if (offset == 0) listOf(sleepNight) else emptyList()

                override suspend fun getJournalEntriesPage(
                    startDate: String?,
                    endDate: String?,
                    limit: Int,
                    offset: Int
                ): List<JournalEntryEntity> = if (offset == 0) listOf(journalEntry) else emptyList()

                override fun listArchiveFiles(
                    startDate: String?,
                    endDate: String?,
                    includeMedia: Boolean
                ): List<ExportFileSource> = if (includeMedia) {
                    listOf(
                        ExportFileSource(
                            archivePath = "media/$date/sample.webp",
                            relativeEncryptedPath = "days/$date/media/sample.webp",
                            openDecryptedStream = { ByteArrayInputStream(sampleMediaBytes) }
                        )
                    )
                } else {
                    emptyList()
                }
            }

            val exportedZipFile = File(scratchDir, "smoke_export.zip")
            val exporter = LifeOsExporter(json = json, pageSize = 50)
            val exportResult = FileOutputStream(exportedZipFile).use { fos ->
                exporter.export(
                    request = ExportRequest(
                        format = ExportFormat.FULL_ZIP,
                        startDate = date,
                        endDate = date,
                        includeMedia = true
                    ),
                    output = fos,
                    dataSource = dataSource,
                    appVersion = "0.1.0-alpha01"
                )
            }

            assertTrue(exportedZipFile.exists())
            assertEquals(1L, exportResult.manifest.files.first { it.path == LifeOsExporter.FILE_EVENTS_JSONL }.rowCount)

            val restoredEvents = mutableListOf<EventEntity>()
            val restoredRollups = mutableListOf<DailyRollupEntity>()
            val restoredTasks = mutableListOf<TaskInstanceEntity>()
            val restoredSleep = mutableListOf<SleepNightEntity>()
            val restoredJournal = mutableListOf<JournalEntryEntity>()
            val restoredFiles = LinkedHashMap<String, ByteArray>()

            val target = object : ImportTarget {
                override suspend fun clearAllForReplace() {
                    restoredEvents.clear()
                    restoredRollups.clear()
                    restoredTasks.clear()
                    restoredSleep.clear()
                    restoredJournal.clear()
                    restoredFiles.clear()
                }

                override suspend fun insertEvents(events: List<EventEntity>) {
                    restoredEvents.addAll(events)
                }

                override suspend fun upsertRollups(rollups: List<DailyRollupEntity>) {
                    restoredRollups.addAll(rollups)
                }

                override suspend fun upsertTaskInstances(tasks: List<TaskInstanceEntity>) {
                    restoredTasks.addAll(tasks)
                }

                override suspend fun upsertSleepNights(nights: List<SleepNightEntity>) {
                    restoredSleep.addAll(nights)
                }

                override suspend fun upsertJournalEntries(entries: List<JournalEntryEntity>) {
                    restoredJournal.addAll(entries)
                }

                override suspend fun writeEncryptedMirrorOrMedia(
                    relativeEncryptedPath: String,
                    input: InputStream
                ) {
                    restoredFiles[relativeEncryptedPath] = cipher.encrypt(input.readBytes())
                }
            }

            val importer = LifeOsImporter(json = json, batchSize = 50)
            val importResult = importer.importZip(
                openZipStream = { FileInputStream(exportedZipFile) },
                mode = ImportMode.REPLACE_ALL,
                target = target
            )

            assertTrue("Expected ART round-trip import to succeed: ${importResult.errors}", importResult.success)
            assertEquals(1, restoredEvents.size)
            assertEquals("art-smoke-ev-1", restoredEvents[0].id)
            assertEquals(1, restoredRollups.size)
            assertEquals(1, restoredTasks.size)
            assertEquals("=SUM(A1) Smoke Task", restoredTasks[0].title)
            assertEquals(1, restoredSleep.size)
            assertEquals(1, restoredJournal.size)
            assertArrayEquals(sampleMediaBytes, restoredFiles["days/$date/media/sample.webp"])

            // Also verify missing manifest entry fails cleanly on-device without mutating target
            val missingEntryZip = File(scratchDir, "missing_entry.zip")
            val entries = LinkedHashMap<String, ByteArray>()
            ZipInputStream(FileInputStream(exportedZipFile)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entries[entry.name] = zis.readBytes()
                    zis.closeEntry()
                }
            }
            entries.remove("media/$date/sample.webp")
            ZipOutputStream(FileOutputStream(missingEntryZip)).use { zos ->
                for ((name, bytes) in entries) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(bytes)
                    zos.closeEntry()
                }
            }

            val failedResult = importer.importZip(
                openZipStream = { FileInputStream(missingEntryZip) },
                mode = ImportMode.REPLACE_ALL,
                target = target
            )
            assertFalse(failedResult.success)
            assertTrue(
                failedResult.errors.any {
                    it.code == ImportErrorCode.MISSING_ARCHIVE_FILE &&
                        it.filePath == "media/$date/sample.webp"
                }
            )
        } finally {
            scratchDir.deleteRecursively()
        }
    }
}
