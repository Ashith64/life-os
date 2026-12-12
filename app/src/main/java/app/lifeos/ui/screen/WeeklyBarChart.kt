package app.lifeos.ui.screen

/**
 * Shared daily series item consumed by Obsidian spline charts and ViewModels.
 */
data class WeeklyBarDayItem(
    val localDate: String,
    val shortLabel: String,
    val durationMs: Long
)
