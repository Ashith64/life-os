package app.lifeos.ui.sleep

import app.lifeos.ui.screen.WeeklyBarDayItem

data class SleepNightDisplayItem(
    val id: Long,
    val nightDate: String,
    val bedTs: Long,
    val wakeTs: Long,
    val bedLabel: String,
    val wakeLabel: String,
    val durationMs: Long,
    val durationLabel: String,
    val awakenings: Int,
    val confidence: Float,
    val confidenceLabel: String,
    val verified: Boolean,
    val source: String,
    val nap: Boolean,
    val quality: Int? = null
)

data class SleepUiState(
    val todayDate: String = "",
    val selectedDate: String = "",
    val windowDays: Int = 7,
    val primaryNight: SleepNightDisplayItem? = null,
    val naps: List<SleepNightDisplayItem> = emptyList(),
    val recentNights: List<SleepNightDisplayItem> = emptyList(),
    val weeklyBars: List<WeeklyBarDayItem> = emptyList(),
    val editingNight: SleepNightDisplayItem? = null,
    val editingDateOverride: String? = null,
    val isRecomputing: Boolean = false
)
