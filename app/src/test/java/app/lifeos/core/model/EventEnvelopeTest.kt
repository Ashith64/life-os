package app.lifeos.core.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EventEnvelopeTest {

    private val json = EventEnvelope.DefaultJson

    @Test
    fun serialize_usesExactSnakeCaseKeysFromDataSchema() {
        val envelope = EventEnvelope(
            id = "550e8400-e29b-41d4-a716-446655440000",
            tsUtc = 1_765_260_000_000L,
            tzOffsetMin = 330,
            localDate = "2026-12-09",
            stream = EventStreams.SCREEN,
            type = "SCREEN_INTERACTIVE",
            payload = buildJsonObject {
                put("package", "android")
                put("interactive", true)
            },
            source = "usage_stats",
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = "0.1.0-alpha01"
        )

        val encoded = json.encodeToString(envelope)

        assertTrue(encoded.contains("\"id\":\"550e8400-e29b-41d4-a716-446655440000\""))
        assertTrue(encoded.contains("\"ts_utc\":1765260000000"))
        assertTrue(encoded.contains("\"tz_offset_min\":330"))
        assertTrue(encoded.contains("\"local_date\":\"2026-12-09\""))
        assertTrue(encoded.contains("\"stream\":\"screen\""))
        assertTrue(encoded.contains("\"type\":\"SCREEN_INTERACTIVE\""))
        assertTrue(encoded.contains("\"payload\":{"))
        assertTrue(encoded.contains("\"source\":\"usage_stats\""))
        assertTrue(encoded.contains("\"schema_version\":1"))
        assertTrue(encoded.contains("\"app_version\":\"0.1.0-alpha01\""))

        val decoded = json.decodeFromString<EventEnvelope>(encoded)
        assertEquals(envelope, decoded)
    }

    @Test
    fun entityRoundTrip_preservesAllFields() {
        val original = EventEnvelope(
            id = "11111111-2222-3333-4444-555555555555",
            tsUtc = 1_765_261_234_567L,
            tzOffsetMin = 330,
            localDate = "2026-12-09",
            stream = EventStreams.HEARTBEAT,
            type = "WORKER_TICK",
            payload = buildJsonObject { put("battery_pct", 84) },
            source = "work_manager",
            schemaVersion = 1,
            appVersion = "0.1.0-alpha01"
        )

        val entity = original.toEntity(json)
        val roundTripped = entity.toEnvelope(json)

        assertEquals(original, roundTripped)
    }
}
