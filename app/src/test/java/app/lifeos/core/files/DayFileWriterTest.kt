package app.lifeos.core.files

import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.security.NoOpCipher
import app.lifeos.security.StorageCipher
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

class DayFileWriterTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun writeDay_createsExpectedLayoutSortsDeterministicallyAndIsIdempotent() {
        val writer = DayFileWriter(rootDir = tempFolder.root, cipher = NoOpCipher())

        val e2 = sampleEvent(id = "b", tsUtc = 2_000L, stream = EventStreams.SCREEN)
        val e1 = sampleEvent(id = "a", tsUtc = 1_000L, stream = EventStreams.SCREEN)
        val eApp = sampleEvent(id = "c", tsUtc = 1_500L, stream = EventStreams.APP_SESSION)
        val eMisc = sampleEvent(id = "d", tsUtc = 3_000L, stream = EventStreams.HEARTBEAT)

        val snapshot = DaySnapshot(
            localDate = "2026-12-09",
            events = listOf(e2, e1, eApp, eMisc),
            tasksJson = """{"schema_version":1,"tasks":[]}""",
            journalJson = """{"schema_version":1,"free_text":"calm day"}""",
            sleepJson = """{"schema_version":1,"nights":[]}""",
            rollupJson = """{"schema_version":1,"metrics":{}}"""
        )

        val firstRun = writer.writeDay(snapshot)
        val secondRun = writer.writeDay(snapshot.copy(events = listOf(eMisc, e1, eApp, e2)))

        // Idempotent: identical relative paths and SHA-256 hashes across regenerations.
        assertEquals(
            firstRun.map { it.relativePath to it.sha256 },
            secondRun.map { it.relativePath to it.sha256 }
        )

        val paths = firstRun.map { it.relativePath }
        assertTrue(paths.contains("days/2026-12-09/events_screen.jsonl"))
        assertTrue(paths.contains("days/2026-12-09/events_app_session.jsonl"))
        assertTrue(paths.contains("days/2026-12-09/events_misc.jsonl"))
        assertTrue(paths.contains("days/2026-12-09/tasks.json"))
        assertTrue(paths.contains("days/2026-12-09/journal.json"))
        assertTrue(paths.contains("days/2026-12-09/sleep.json"))
        assertTrue(paths.contains("days/2026-12-09/rollup.json"))
        assertFalse(paths.contains("days/2026-12-09/events_web.jsonl"))

        // Verify deterministic timestamp ordering in events_screen.jsonl
        val screenLines = File(tempFolder.root, "days/2026-12-09/events_screen.jsonl")
            .readLines(StandardCharsets.UTF_8)
        assertEquals(2, screenLines.size)
        assertTrue(screenLines[0].contains("\"id\":\"a\""))
        assertTrue(screenLines[1].contains("\"id\":\"b\""))
    }

    @Test
    fun writeDay_routesEveryWriteAndReadThroughStorageCipher() {
        val xorCipher = XorTestCipher(keyByte = 0x5A)
        val writer = DayFileWriter(rootDir = tempFolder.root, cipher = xorCipher)

        val snapshot = DaySnapshot(
            localDate = "2026-12-09",
            journalJson = """{"schema_version":1,"free_text":"secret note"}"""
        )

        val written = writer.writeDay(snapshot)
        assertEquals(1, written.size)

        // Raw bytes on disk must not be plaintext.
        val rawDiskText = written.first().file.readText(StandardCharsets.UTF_8)
        assertFalse(rawDiskText.contains("secret note"))

        // Reading back via DayFileWriter decrypts cleanly.
        val decrypted = String(writer.readFile("days/2026-12-09/journal.json"), StandardCharsets.UTF_8)
        assertEquals("""{"schema_version":1,"free_text":"secret note"}""", decrypted)
    }

    @Test
    fun writeDay_removesStaleFilesWhenStreamBecomesEmpty() {
        val writer = DayFileWriter(rootDir = tempFolder.root, cipher = NoOpCipher())
        val webEvent = sampleEvent(id = "w1", tsUtc = 1_000L, stream = EventStreams.WEB)

        writer.writeDay(DaySnapshot(localDate = "2026-12-09", events = listOf(webEvent)))
        val webFile = File(tempFolder.root, "days/2026-12-09/events_web.jsonl")
        assertTrue(webFile.exists())

        // Regenerate without web events -> stale file is removed.
        writer.writeDay(DaySnapshot(localDate = "2026-12-09", events = emptyList()))
        assertFalse(webFile.exists())
    }

    private fun sampleEvent(id: String, tsUtc: Long, stream: String): EventEnvelope = EventEnvelope(
        id = id,
        tsUtc = tsUtc,
        tzOffsetMin = 330,
        localDate = "2026-12-09",
        stream = stream,
        type = "TEST_EVENT",
        payload = buildJsonObject { put("ok", true) },
        source = "unit_test",
        schemaVersion = 1,
        appVersion = "0.1.0-alpha01"
    )

    private class XorTestCipher(private val keyByte: Int) : StorageCipher {
        override fun encrypt(plainBytes: ByteArray, associatedData: ByteArray): ByteArray =
            ByteArray(plainBytes.size) { i -> (plainBytes[i].toInt() xor keyByte).toByte() }

        override fun decrypt(cipherBytes: ByteArray, associatedData: ByteArray): ByteArray =
            encrypt(cipherBytes, associatedData)

        override fun wrapOutputStream(output: OutputStream, associatedData: ByteArray): OutputStream =
            object : ByteArrayOutputStream() {
                override fun close() {
                    output.write(encrypt(toByteArray(), associatedData))
                    output.close()
                }
            }

        override fun wrapInputStream(input: InputStream, associatedData: ByteArray): InputStream =
            ByteArrayInputStream(decrypt(input.readBytes(), associatedData))
    }
}
