package app.lifeos.core.sleep

import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.model.EventEnvelope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DaySleepNightDto(
    @SerialName("id") val id: Long,
    @SerialName("night_date") val nightDate: String,
    @SerialName("bed_ts") val bedTs: Long,
    @SerialName("wake_ts") val wakeTs: Long,
    @SerialName("duration_ms") val durationMs: Long,
    @SerialName("source") val source: String,
    @SerialName("confidence") val confidence: Float,
    @SerialName("verified") val verified: Boolean,
    @SerialName("awakenings") val awakenings: Int,
    @SerialName("nap") val nap: Boolean,
    @SerialName("engine_version") val engineVersion: Int,
    @SerialName("quality") val quality: Int? = null
)

@Serializable
data class DaySleepDocument(
    @SerialName("schema_version") val schemaVersion: Int = EventEnvelope.CURRENT_SCHEMA_VERSION,
    @SerialName("local_date") val localDate: String,
    @SerialName("nights") val nights: List<DaySleepNightDto>
) {
    companion object {
        fun fromEntities(
            localDate: String,
            entities: List<SleepNightEntity>
        ): DaySleepDocument {
            val sorted = entities
                .sortedWith(compareBy<SleepNightEntity>({ it.nap }, { it.bedTs }, { it.id }))
                .map { entity ->
                    DaySleepNightDto(
                        id = entity.id,
                        nightDate = entity.nightDate,
                        bedTs = entity.bedTs,
                        wakeTs = entity.wakeTs,
                        durationMs = (entity.wakeTs - entity.bedTs).coerceAtLeast(0L),
                        source = entity.source,
                        confidence = entity.confidence,
                        verified = entity.verified,
                        awakenings = entity.awakenings,
                        nap = entity.nap,
                        engineVersion = entity.engineVersion,
                        quality = entity.quality
                    )
                }
            return DaySleepDocument(
                schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                localDate = localDate,
                nights = sorted
            )
        }
    }
}
