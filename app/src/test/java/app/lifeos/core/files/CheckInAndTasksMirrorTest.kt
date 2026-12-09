package app.lifeos.core.files

import app.lifeos.core.checkins.CheckInPayload
import app.lifeos.core.checkins.CheckInRepository
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.tasks.TaskStatus
import app.lifeos.security.NoOpCipher
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.encodeToJsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.StandardCharsets

class CheckInAndTasksMirrorTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private val json = EventEnvelope.DefaultJson

    @Test
    fun dayTasksDocument_serializesWithSchemaVersionAndDeterministicOrder() {
        val extra = TaskInstanceEntity(
            id = 2L,
            date = "2026-12-09",
            templateId = null,
            title = "Buy groceries",
            status = TaskStatus.OPEN,
            originDate = "2026-12-08",
            daysOverdue = 1,
            carryOver = true,
            isExtra = true
        )
        val regular = TaskInstanceEntity(
            id = 5L,
            date = "2026-12-09",
            templateId = 1L,
            title = "Meditate",
            status = TaskStatus.DONE,
            completedTs = 1_765_260_000_000L,
            originDate = "2026-12-09",
            daysOverdue = 0,
            carryOver = false,
            isExtra = false
        )

        val doc = DayTasksDocument.fromEntities("2026-12-09", listOf(extra, regular))
        val encoded = json.encodeToString(doc)
        val decoded = json.decodeFromString<DayTasksDocument>(encoded)

        assertEquals(EventEnvelope.CURRENT_SCHEMA_VERSION, decoded.schemaVersion)
        assertEquals("2026-12-09", decoded.localDate)
        assertEquals(2, decoded.tasks.size)
        // Regular tasks precede extras deterministically
        assertEquals("Meditate", decoded.tasks[0].title)
        assertEquals("Buy groceries", decoded.tasks[1].title)
        assertEquals(1, decoded.tasks[1].daysOverdue)
    }

    @Test
    fun dayFileWriter_writesTasksJsonAndCheckInJsonlIdempotently() {
        val writer = DayFileWriter(rootDir = tempFolder.root, cipher = NoOpCipher(), json = json)

        val checkInPayload = CheckInPayload(
            mood = 4,
            energy = 3,
            stress = 2,
            tags = listOf("focus", "work")
        )
        val checkInEvent = EventEnvelope(
            id = "chk-1",
            tsUtc = 1_765_265_000_000L,
            tzOffsetMin = 330,
            localDate = "2026-12-09",
            stream = EventStreams.CHECKIN,
            type = CheckInRepository.TYPE_STATE_CHECKIN,
            payload = json.encodeToJsonElement(checkInPayload),
            source = CheckInRepository.SOURCE_USER,
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = "0.1.0-alpha01"
        )
        val tasksDoc = DayTasksDocument.fromEntities(
            localDate = "2026-12-09",
            entities = listOf(
                TaskInstanceEntity(
                    id = 1L,
                    date = "2026-12-09",
                    templateId = 10L,
                    title = "Workout",
                    status = TaskStatus.DONE,
                    completedTs = 1_765_260_000_000L,
                    originDate = "2026-12-09"
                )
            )
        )

        val snapshot = DaySnapshot(
            localDate = "2026-12-09",
            events = listOf(checkInEvent),
            tasksJson = json.encodeToString(tasksDoc)
        )

        val first = writer.writeDay(snapshot)
        val second = writer.writeDay(snapshot)

        assertEquals(
            first.map { it.relativePath to it.sha256 },
            second.map { it.relativePath to it.sha256 }
        )

        val checkInContent = String(
            writer.readFile("days/2026-12-09/events_checkin.jsonl"),
            StandardCharsets.UTF_8
        )
        assertTrue(checkInContent.contains("\"stream\":\"checkin\""))
        assertTrue(checkInContent.contains("\"mood\":4"))
        assertTrue(checkInContent.contains("\"focus\""))

        val tasksContent = String(
            writer.readFile("days/2026-12-09/tasks.json"),
            StandardCharsets.UTF_8
        )
        assertTrue(tasksContent.contains("\"schema_version\":1"))
        assertTrue(tasksContent.contains("\"Workout\""))
    }
}
