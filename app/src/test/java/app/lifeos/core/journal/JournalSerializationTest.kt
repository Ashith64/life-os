package app.lifeos.core.journal

import app.lifeos.core.db.entity.AttachmentEntity
import app.lifeos.core.db.entity.JournalEntryEntity
import app.lifeos.core.files.DayFileWriter
import app.lifeos.core.files.DaySnapshot
import app.lifeos.core.model.EventEnvelope
import app.lifeos.security.NoOpCipher
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.StandardCharsets

class JournalSerializationTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private val json = EventEnvelope.DefaultJson

    @Test
    fun answerCodec_preservesQuestionTextSnapshotsAndKeyOrder() {
        val original = mapOf(
            "2" to JournalAnswerSnapshot(
                questionText = "What drained your energy?",
                answer = "Long meetings"
            ),
            "1" to JournalAnswerSnapshot(
                questionText = "What went well today?",
                answer = "Finished Phase 2 Slice 3"
            )
        )

        val encoded = JournalAnswerCodec.encode(original, json)
        val decoded = JournalAnswerCodec.decode(encoded, json)

        assertEquals(original, decoded)
        assertTrue(encoded.indexOf("\"1\"") < encoded.indexOf("\"2\""))
    }

    @Test
    fun dayJournalDocument_writesAndRegeneratesIdempotentlyViaDayFileWriter() {
        val answersJson = JournalAnswerCodec.encode(
            mapOf(
                "10" to JournalAnswerSnapshot(
                    questionText = "One win today?",
                    answer = "Shipped journal persistence"
                )
            ),
            json
        )
        val entry = JournalEntryEntity(
            id = 42L,
            localDate = "2026-12-09",
            answers = answersJson,
            freeText = "Calm evening walk.",
            mood = 5
        )
        val attachment = AttachmentEntity(
            id = 7L,
            entryId = 42L,
            relativePath = "days/2026-12-09/media/photo_193000.webp",
            mime = "image/webp",
            size = 128_400L,
            sha256 = "abcdef0123456789"
        )

        val doc = DayJournalDocument.fromEntity(entry, listOf(attachment), json)
        val encodedDoc = json.encodeToString(doc)

        val writer = DayFileWriter(rootDir = tempFolder.root, cipher = NoOpCipher(), json = json)
        val snapshot = DaySnapshot(
            localDate = "2026-12-09",
            journalJson = encodedDoc
        )

        val first = writer.writeDay(snapshot)
        val second = writer.writeDay(snapshot)

        assertEquals(
            first.map { it.relativePath to it.sha256 },
            second.map { it.relativePath to it.sha256 }
        )

        val diskContent = String(
            writer.readFile("days/2026-12-09/journal.json"),
            StandardCharsets.UTF_8
        )
        val decodedDoc = json.decodeFromString<DayJournalDocument>(diskContent)

        assertEquals(EventEnvelope.CURRENT_SCHEMA_VERSION, decodedDoc.schemaVersion)
        assertEquals("2026-12-09", decodedDoc.localDate)
        assertEquals(5, decodedDoc.mood)
        assertEquals("One win today?", decodedDoc.answers["10"]?.questionText)
        assertEquals("Shipped journal persistence", decodedDoc.answers["10"]?.answer)
        assertEquals("Calm evening walk.", decodedDoc.freeText)
        assertEquals(1, decodedDoc.attachments.size)
        assertEquals("days/2026-12-09/media/photo_193000.webp", decodedDoc.attachments[0].relativePath)
    }
}
