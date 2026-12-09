package app.lifeos.collectors.usage

/**
 * The 9 UsageStatsManager event types proven in Spike A on Samsung Galaxy M35 5G.
 * [sortOrder] ensures deterministic ordering when multiple events share the same millisecond
 * (closing events run before opening events).
 */
enum class UsageEventType(val sortOrder: Int) {
    ACTIVITY_PAUSED(1),
    ACTIVITY_STOPPED(2),
    SCREEN_NON_INTERACTIVE(3),
    KEYGUARD_SHOWN(4),
    DEVICE_SHUTDOWN(5),
    DEVICE_STARTUP(6),
    SCREEN_INTERACTIVE(7),
    KEYGUARD_HIDDEN(8),
    ACTIVITY_RESUMED(9)
}

data class RawUsageEvent(
    val tsUtc: Long,
    val type: UsageEventType,
    val packageName: String = "",
    val className: String? = null
)
