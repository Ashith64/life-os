package app.lifeos.spikea.domain

enum class UsageEventType(val displayName: String) {
    SCREEN_INTERACTIVE("SCREEN_INTERACTIVE"),
    SCREEN_NON_INTERACTIVE("SCREEN_NON_INTERACTIVE"),
    KEYGUARD_SHOWN("KEYGUARD_SHOWN"),
    KEYGUARD_HIDDEN("KEYGUARD_HIDDEN"),
    ACTIVITY_RESUMED("ACTIVITY_RESUMED"),
    ACTIVITY_PAUSED("ACTIVITY_PAUSED"),
    ACTIVITY_STOPPED("ACTIVITY_STOPPED"),
    DEVICE_SHUTDOWN("DEVICE_SHUTDOWN"),
    DEVICE_STARTUP("DEVICE_STARTUP")
}

data class RawUsageEvent(
    val timestampMs: Long,
    val type: UsageEventType,
    val packageName: String,
    val className: String? = null
)

data class AnnotatedUsageEvent(
    val id: String,
    val event: RawUsageEvent,
    val isForceClosed: Boolean = false,
    val forceClosedPackages: List<String> = emptyList(),
    val isIgnoredBetweenShutdownAndStartup: Boolean = false
)

data class AppForegroundTotal(
    val packageName: String,
    val appLabel: String,
    val durationMs: Long
)

enum class CloserMetric {
    SCREEN_ON,
    APP_FOREGROUND,
    EQUAL
}

data class MetricDelta(
    val measuredMinutes: Double,
    val diffMinutes: Double,
    val diffPercent: Double?
)

data class DigitalWellbeingComparison(
    val digitalWellbeingMinutes: Double,
    val screenOnDelta: MetricDelta,
    val appForegroundDelta: MetricDelta,
    val closerMetric: CloserMetric
)

data class DayUsageReport(
    val dayStartMs: Long,
    val dayEndMs: Long,
    val totalScreenOnMs: Long,
    val totalAppForegroundMs: Long,
    val unlockCount: Int,
    val eventCounts: Map<UsageEventType, Int>,
    val perAppForeground: List<AppForegroundTotal>,
    val timeline: List<AnnotatedUsageEvent>
)
