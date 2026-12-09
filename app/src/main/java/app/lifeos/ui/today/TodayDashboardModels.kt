package app.lifeos.ui.today

data class TodayGlanceMetrics(
    val sleepDurationFormatted: String = "—",
    val sleepSubtitle: String = "No sleep logged",
    val sleepVerified: Boolean = false,
    val screenTimeFormatted: String = "0m",
    val screenSubtitle: String = "0 unlocks",
    val tasksDoneCount: Int = 0,
    val tasksTotalCount: Int = 0,
    val moodEnergySummary: String = "—",
    val checkInCount: Int = 0,
    val stepCount: Int = 0,
    val notificationCount: Int = 0,
    val webVisitCount: Int = 0
)

data class TrendMetricSummary(
    val formattedValue: String,
    val deltaText: String? = null,
    val sampleDays: Int = 0,
    val hasEnoughData: Boolean = false
)
