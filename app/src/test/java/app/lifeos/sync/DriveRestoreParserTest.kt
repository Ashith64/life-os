package app.lifeos.sync

import app.lifeos.core.files.DayFileWriter
import app.lifeos.core.files.DaySnapshot
import app.lifeos.core.files.DayTaskItemDto
import app.lifeos.core.files.DayTasksDocument
import app.lifeos.core.journal.DayJournalAttachmentDto
import app.lifeos.core.journal.DayJournalDocument
import app.lifeos.core.journal.JournalAnswerSnapshot
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.sleep.DaySleepDocument
import app.lifeos.core.sleep.DaySleepNightDto
import app.lifeos.security.NoOpCipher
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DriveRestoreParserTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val cipher = NoOpCipher()
    private val json = EventEnvelope.DefaultJson

    @Test
    fun roundTripsFullDayWrittenByDayFileWriter() {
        val rootDir = tempFolder.newFolder("LifeLog")
        val writer = DayFileWriter(rootDir = rootDir, cipher = cipher, json = json)
        val parser = DriveRestoreParser(cipher = cipher, json = json)
        val date = "2026-12-09"

        val screenEvent = EventEnvelope(
            id = "00000000-0000-0000-0000-000000000001",
            tsUtc = 1_796_780_000_000L,
            tzOffsetMin = 330,
            localDate = date,
            stream = EventStreams.SCREEN,
            type = "SCREEN_INTERACTIVE",
            payload = buildJsonObject { put("package_name", "android") },
            source = "usage_stats",
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = "0.1.0-alpha01"
        )
        val checkinEvent = EventEnvelope(
            id = "00000000-0000-0000-0000-000000000002",
            tsUtc = 1_796_790_000_000L,
            tzOffsetMin = 330,
            localDate = date,
            stream = EventStreams.CHECKIN,
            type = "CHECKIN",
            payload = buildJsonObject {
                put("mood", 4)
                put("energy", 3)
                put("stress", 2)
            },
            source = "user",
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = "0.1.0-alpha01"
        )

        val tasksDoc = DayTasksDocument(
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            localDate = date,
            tasks = listOf(
                DayTaskItemDto(
                    id = 10L,
                    date = date,
                    templateId = 1L,
                    title = "Morning walk",
                    status = "done",
                    completedTs = 1_796_785_000_000L,
                    originDate = date,
                    daysOverdue = 0,
                    carryOver = false,
                    isExtra = false
                ),
                DayTaskItemDto(
                    id = 11L,
                    date = date,
                    templateId = null,
                    title = "Submit lab report",
                    status = "open",
                    completedTs = null,
                    originDate = "2026-12-08",
                    daysOverdue = 1,
                    carryOver = true,
                    isExtra = true
                )
            )
        )

        val journalDoc = DayJournalDocument(
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            localDate = date,
            mood = 4,
            answers = mapOf(
                "1" to JournalAnswerSnapshot(
                    questionText = "What went well today?",
                    answer = "Finished Drive restore parser tests."
                )
            ),
            freeText = "Calm and productive evening.",
            attachments = listOf(
                DayJournalAttachmentDto(
                    id = 42L,
                    relativePath = "days/2026-12-09/media/photo_081500.webp",
                    mime = "image/webp",
                    size = 204_800L,
                    sha256 = "abc123def456"
                )
            )
        )

        val sleepDoc = DaySleepDocument(
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            localDate = date,
            nights = listOf(
                DaySleepNightDto(
                    id = 7L,
                    nightDate = date,
                    bedTs = 1_796_751_000_000L,
                    wakeTs = 1_796_778_000_000L,
                    durationMs = 27_000_000L,
                    source = "auto",
                    confidence = 0.88f,
                    verified = true,
                    awakenings = 1,
                    nap = false,
                    engineVersion = 1
                )
            )
        )

        val rollupJson = """{"schema_version":1,"rollup_version":2,"local_date":"2026-12-09","computed_at_utc":1796800000000}"""

        writer.writeDay(
            DaySnapshot(
                localDate = date,
                events = listOf(checkinEvent, screenEvent),
                tasksJson = json.encodeToString(tasksDoc),
                journalJson = json.encodeToString(journalDoc),
                sleepJson = json.encodeToString(sleepDoc),
                rollupJson = rollupJson
            )
        )

        val restored = parser.parseDayDirectory(rootDir = rootDir, localDate = date)

        assertEquals(date, restored.localDate)
        assertEquals(listOf(screenEvent, checkinEvent), restored.events)
        assertEquals(tasksDoc, restored.tasks)
        assertEquals(journalDoc, restored.journal)
        assertEquals(sleepDoc, restored.sleep)
        assertEquals(rollupJson, restored.rollupJson)
    }

    @Test
    fun missingDayDirectoryReturnsEmptyRestoredDayData() {
        val rootDir = tempFolder.newFolder("LifeLogEmpty")
        val parser = DriveRestoreParser(cipher = cipher, json = json)

        val restored = parser.parseDayDirectory(rootDir = rootDir, localDate = "2026-12-09")

        assertEquals("2026-12-09", restored.localDate)
        assertTrue(restored.events.isEmpty())
        assertNull(restored.tasks)
        assertNull(restored.journal)
        assertNull(restored.sleep)
        assertNull(restored.rollupJson)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedSchemaVersionInEventsJsonl() {
        val rootDir = tempFolder.newFolder("LifeLogBadEventSchema")
        val date = "2026-12-09"
        val dayDir = File(rootDir, "days/$date").apply { mkdirs() }

        val futureEvent = EventEnvelope(
            id = "00000000-0000-0000-0000-000000000099",
            tsUtc = 1_796_780_000_000L,
            tzOffsetMin = 330,
            localDate = date,
            stream = EventStreams.SCREEN,
            type = "SCREEN_INTERACTIVE",
            payload = buildJsonObject { put("package_name", "android") },
            source = "usage_stats",
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION + 1,
            appVersion = "9.9.9"
        )
        File(dayDir, DayFileWriter.FILE_EVENTS_SCREEN).writeText(json.encodeToString(futureEvent) + "\n")

        val parser = DriveRestoreParser(cipher = cipher, json = json)
        parser.parseDayDirectory(rootDir = rootDir, localDate = date)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedSchemaVersionInTasksJson() {
        val rootDir = tempFolder.newFolder("LifeLogBadTasksSchema")
        val date = "2026-12-09"
        val dayDir = File(rootDir, "days/$date").apply { mkdirs() }

        val futureTasks = DayTasksDocument(
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION + 2,
            localDate = date,
            tasks = emptyList()
        )
        File(dayDir, DayFileWriter.FILE_TASKS).writeText(json.encodeToString(futureTasks))

        val parser = DriveRestoreParser(cipher = cipher, json = json)
        parser.parseDayDirectory(rootDir = rootDir, localDate = date)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedSchemaVersionInJournalJson() {
        val rootDir = tempFolder.newFolder("LifeLogBadJournalSchema")
        val date = "2026-12-09"
        val dayDir = File(rootDir, "days/$date").apply { mkdirs() }

        val futureJournal = DayJournalDocument(
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION + 1,
            localDate = date
        )
        File(dayDir, DayFileWriter.FILE_JOURNAL).writeText(json.encodeToString(futureJournal))

        val parser = DriveRestoreParser(cipher = cipher, json = json)
        parser.parseDayDirectory(rootDir = rootDir, localDate = date)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedSchemaVersionInSleepJson() {
        val rootDir = tempFolder.newFolder("LifeLogBadSleepSchema")
        val date = "2026-12-09"
        val dayDir = File(rootDir, "days/$date").apply { mkdirs() }

        val futureSleep = DaySleepDocument(
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION + 1,
            localDate = date,
            nights = emptyList()
        )
        File(dayDir, DayFileWriter.FILE_SLEEP).writeText(json.encodeToString(futureSleep))

        val parser = DriveRestoreParser(cipher = cipher, json = json)
        parser.parseDayDirectory(rootDir = rootDir, localDate = date)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedSchemaVersionInRollupJson() {
        val rootDir = tempFolder.newFolder("LifeLogBadRollupSchema")
        val date = "2026-12-09"
        val dayDir = File(rootDir, "days/$date").apply { mkdirs() }

        val futureVersion = EventEnvelope.CURRENT_SCHEMA_VERSION + 1
        File(dayDir, DayFileWriter.FILE_ROLLUP).writeText(
            """{"schema_version":$futureVersion,"local_date":"$date"}"""
        )

        val parser = DriveRestoreParser(cipher = cipher, json = json)
        parser.parseDayDirectory(rootDir = rootDir, localDate = date)
    }

    @Test
    fun ignoresBlankLinesInJsonlFiles() {
        val rootDir = tempFolder.newFolder("LifeLogBlankLines")
        val date = "2026-12-09"
        val dayDir = File(rootDir, "days/$date").apply { mkdirs() }

        val event = EventEnvelope(
            id = "00000000-0000-0000-0000-000000000005",
            tsUtc = 1_796_780_000_000L,
            tzOffsetMin = 330,
            localDate = date,
            stream = EventStreams.SCREEN,
            type = "KEYGUARD_HIDDEN",
            payload = buildJsonObject { put("package_name", "android") },
            source = "usage_stats",
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = "0.1.0-alpha01"
        )
        File(dayDir, DayFileWriter.FILE_EVENTS_SCREEN).writeText(
            "\n\n${json.encodeToString(event)}\n   \n"
        )

        val parser = DriveRestoreParser(cipher = cipher, json = json)
        val restored = parser.parseDayDirectory(rootDir = rootDir, localDate = date)

        assertNotNull(restored)
        assertEquals(1, restored.events.size)
        assertEquals(event, restored.events.single())
    }
}
