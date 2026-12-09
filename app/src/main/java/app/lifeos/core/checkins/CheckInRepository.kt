package app.lifeos.core.checkins

import app.lifeos.BuildConfig
import app.lifeos.core.db.dao.EventDao
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.model.toEnvelope
import app.lifeos.core.time.DayCutoff
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class CheckInPayload(
    @SerialName("mood")
    val mood: Int? = null,
    @SerialName("energy")
    val energy: Int? = null,
    @SerialName("stress")
    val stress: Int? = null,
    @SerialName("tags")
    val tags: List<String> = emptyList()
)

data class CheckInRecord(
    val id: String,
    val tsUtc: Long,
    val tzOffsetMin: Int,
    val localDate: String,
    val mood: Int?,
    val energy: Int?,
    val stress: Int?,
    val tags: List<String>
)

@Singleton
class CheckInRepository @Inject constructor(
    private val eventDao: EventDao
) {
    private val json: Json = EventEnvelope.DefaultJson

    fun observeCheckInsForDate(localDate: String): Flow<List<CheckInRecord>> {
        return eventDao.observeByDateAndStream(localDate, EventStreams.CHECKIN).map { entities ->
            entities.mapNotNull { entity ->
                runCatching {
                    val envelope = entity.toEnvelope(json)
                    val payload = json.decodeFromJsonElement<CheckInPayload>(envelope.payload)
                    CheckInRecord(
                        id = envelope.id,
                        tsUtc = envelope.tsUtc,
                        tzOffsetMin = envelope.tzOffsetMin,
                        localDate = envelope.localDate,
                        mood = payload.mood,
                        energy = payload.energy,
                        stress = payload.stress,
                        tags = payload.tags
                    )
                }.getOrNull()
            }
        }
    }

    suspend fun logCheckIn(
        mood: Int?,
        energy: Int?,
        stress: Int?,
        tags: List<String>,
        cutoffHour: Int,
        nowUtcMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        require(mood != null || energy != null || stress != null) {
            "At least one of mood, energy, or stress must be provided"
        }
        mood?.let { require(it in 1..5) { "mood must be in 1..5" } }
        energy?.let { require(it in 1..5) { "energy must be in 1..5" } }
        stress?.let { require(it in 1..5) { "stress must be in 1..5" } }

        val tzOffsetMin = zoneId.rules.getOffset(Instant.ofEpochMilli(nowUtcMs)).totalSeconds / 60
        val localDate = DayCutoff.deriveLocalDate(nowUtcMs, tzOffsetMin, cutoffHour)
        val cleanTags = tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().sorted()

        val payload = CheckInPayload(
            mood = mood,
            energy = energy,
            stress = stress,
            tags = cleanTags
        )

        val envelope = EventEnvelope(
            id = UUID.randomUUID().toString(),
            tsUtc = nowUtcMs,
            tzOffsetMin = tzOffsetMin,
            localDate = localDate,
            stream = EventStreams.CHECKIN,
            type = TYPE_STATE_CHECKIN,
            payload = json.encodeToJsonElement(payload),
            source = SOURCE_USER,
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = BuildConfig.VERSION_NAME
        )

        eventDao.insertAll(listOf(envelope.toEntity(json)))
        return localDate
    }

    companion object {
        const val TYPE_STATE_CHECKIN = "state_checkin"
        const val SOURCE_USER = "user"
    }
}
