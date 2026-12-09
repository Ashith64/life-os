package app.lifeos.core.model

import app.lifeos.core.db.entity.EventEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

object EventStreams {
    const val SCREEN = "screen"
    const val APP_SESSION = "app_session"
    const val WEB = "web"
    const val BATTERY = "battery"
    const val SLEEP_API = "sleep_api"
    const val HEARTBEAT = "heartbeat"
    const val NOTIF_COUNT = "notif_count"
    const val STEPS = "steps"
    const val CHECKIN = "checkin"
    const val PLACE = "place"
}

@Serializable
data class EventEnvelope(
    @SerialName("id")
    val id: String,
    @SerialName("ts_utc")
    val tsUtc: Long,
    @SerialName("tz_offset_min")
    val tzOffsetMin: Int,
    @SerialName("local_date")
    val localDate: String,
    @SerialName("stream")
    val stream: String,
    @SerialName("type")
    val type: String,
    @SerialName("payload")
    val payload: JsonElement,
    @SerialName("source")
    val source: String,
    @SerialName("schema_version")
    val schemaVersion: Int,
    @SerialName("app_version")
    val appVersion: String
) {
    fun toEntity(json: Json = DefaultJson): EventEntity = EventEntity(
        id = id,
        tsUtc = tsUtc,
        tzOffsetMin = tzOffsetMin,
        localDate = localDate,
        stream = stream,
        type = type,
        payload = json.encodeToString(payload),
        source = source,
        schemaVersion = schemaVersion,
        appVersion = appVersion
    )

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1

        val DefaultJson: Json = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
            explicitNulls = false
        }
    }
}

fun EventEntity.toEnvelope(json: Json = EventEnvelope.DefaultJson): EventEnvelope = EventEnvelope(
    id = id,
    tsUtc = tsUtc,
    tzOffsetMin = tzOffsetMin,
    localDate = localDate,
    stream = stream,
    type = type,
    payload = json.parseToJsonElement(payload),
    source = source,
    schemaVersion = schemaVersion,
    appVersion = appVersion
)
