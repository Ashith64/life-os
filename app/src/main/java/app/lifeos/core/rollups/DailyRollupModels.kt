package app.lifeos.core.rollups

import app.lifeos.core.model.EventEnvelope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AppUsageSummary(
    @SerialName("package_name")
    val packageName: String,
    @SerialName("duration_ms")
    val durationMs: Long,
    @SerialName("session_count")
    val sessionCount: Int
)

@Serializable
data class DomainVisitSummary(
    @SerialName("domain")
    val domain: String,
    @SerialName("visit_count")
    val visitCount: Int
)

@Serializable
data class DailyRollupMetrics(
    @SerialName("schema_version")
    val schemaVersion: Int = EventEnvelope.CURRENT_SCHEMA_VERSION,
    @SerialName("rollup_version")
    val rollupVersion: Int = CURRENT_ROLLUP_VERSION,
    @SerialName("local_date")
    val localDate: String,
    @SerialName("computed_at_utc")
    val computedAtUtc: Long,
    @SerialName("total_screen_on_ms")
    val totalScreenOnMs: Long = 0L,
    @SerialName("total_app_foreground_ms")
    val totalAppForegroundMs: Long = 0L,
    @SerialName("unlock_count")
    val unlockCount: Int = 0,
    @SerialName("screen_on_count")
    val screenOnCount: Int = 0,
    @SerialName("top_apps")
    val topApps: List<AppUsageSummary> = emptyList(),
    @SerialName("tasks_done")
    val tasksDone: Int = 0,
    @SerialName("tasks_done_late")
    val tasksDoneLate: Int = 0,
    @SerialName("tasks_missed")
    val tasksMissed: Int = 0,
    @SerialName("tasks_open")
    val tasksOpen: Int = 0,
    @SerialName("checkin_count")
    val checkInCount: Int = 0,
    @SerialName("avg_mood")
    val avgMood: Double? = null,
    @SerialName("avg_energy")
    val avgEnergy: Double? = null,
    @SerialName("avg_stress")
    val avgStress: Double? = null,
    @SerialName("sleep_bed_ts")
    val sleepBedTs: Long? = null,
    @SerialName("sleep_wake_ts")
    val sleepWakeTs: Long? = null,
    @SerialName("sleep_duration_ms")
    val sleepDurationMs: Long? = null,
    @SerialName("sleep_confidence")
    val sleepConfidence: Float? = null,
    @SerialName("sleep_verified")
    val sleepVerified: Boolean? = null,
    @SerialName("web_visit_count")
    val webVisitCount: Int = 0,
    @SerialName("web_unavailable_count")
    val webUnavailableCount: Int = 0,
    @SerialName("top_domains")
    val topDomains: List<DomainVisitSummary> = emptyList(),
    @SerialName("notification_count")
    val notificationCount: Int = 0,
    @SerialName("step_count")
    val stepCount: Int = 0
) {
    companion object {
        const val CURRENT_ROLLUP_VERSION = 3
    }
}
