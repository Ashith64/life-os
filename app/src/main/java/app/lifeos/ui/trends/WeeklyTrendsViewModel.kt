package app.lifeos.ui.trends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.rollups.DailyRollupRepository
import app.lifeos.core.rollups.DailyTrendPoint
import app.lifeos.core.rollups.WeeklyTrendsCalculator
import app.lifeos.core.rollups.WeeklyTrendsReport
import app.lifeos.core.time.DayCutoff
import app.lifeos.ui.screen.WeeklyBarDayItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

data class WeeklyTrendsUiState(
    val windowDays: Int = 7,
    val dateRangeLabel: String = "",
    val selectedDate: String = "",
    val report: WeeklyTrendsReport = WeeklyTrendsCalculator.compute(emptyList(), windowDays = 7),
    val sleepBars: List<WeeklyBarDayItem> = emptyList(),
    val screenBars: List<WeeklyBarDayItem> = emptyList(),
    val selectedDayPoint: DailyTrendPoint? = null
)

private data class TrendsQueryWindow(
    val windowDays: Int,
    val previousStart: String,
    val currentStart: String,
    val todayDate: String
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WeeklyTrendsViewModel @Inject constructor(
    private val dailyRollupRepository: DailyRollupRepository,
    preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val windowDaysFlow = MutableStateFlow(7)
    private val selectedDateOverrideFlow = MutableStateFlow<String?>(null)

    private val queryWindowFlow = combine(
        preferencesRepository.preferences.map { it.dayCutoffHour }.distinctUntilChanged(),
        windowDaysFlow
    ) { cutoffHour, windowDays ->
        val nowMs = System.currentTimeMillis()
        val tzOffsetMin = ZoneId.systemDefault().rules
            .getOffset(Instant.ofEpochMilli(nowMs))
            .totalSeconds / 60
        val today = DayCutoff.deriveLocalDate(nowMs, tzOffsetMin, cutoffHour)
        val parsedToday = LocalDate.parse(today)
        val currentStart = parsedToday
            .minusDays(windowDays.toLong() - 1L)
            .format(DateTimeFormatter.ISO_LOCAL_DATE)
        val previousStart = parsedToday
            .minusDays((windowDays.toLong() * 2L) - 1L)
            .format(DateTimeFormatter.ISO_LOCAL_DATE)

        TrendsQueryWindow(
            windowDays = windowDays,
            previousStart = previousStart,
            currentStart = currentStart,
            todayDate = today
        )
    }.distinctUntilChanged()

    val uiState: StateFlow<WeeklyTrendsUiState> = queryWindowFlow
        .flatMapLatest { window ->
            combine(
                dailyRollupRepository.observeRollupsInRange(window.previousStart, window.todayDate),
                selectedDateOverrideFlow
            ) { allRollups, selectedOverride ->
                val (currentRollups, previousRollups) = allRollups.partition {
                    it.localDate >= window.currentStart
                }

                val report = WeeklyTrendsCalculator.compute(
                    currentWindowRollups = currentRollups,
                    previousWindowRollups = previousRollups,
                    windowDays = window.windowDays
                )

                val windowDates = buildWindowDates(window.currentStart, window.windowDays)
                val effectiveSelected = selectedOverride
                    ?.takeIf { it in windowDates }
                    ?: window.todayDate

                val rollupByDate = currentRollups.associateBy { it.localDate }
                val sleepBars = windowDates.mapIndexed { idx, dateStr ->
                    val label = formatAxisDayLabel(dateStr, window.windowDays, idx)
                    val durationMs = rollupByDate[dateStr]?.sleepDurationMs?.coerceAtLeast(0L) ?: 0L
                    WeeklyBarDayItem(
                        localDate = dateStr,
                        shortLabel = label,
                        durationMs = durationMs
                    )
                }

                val screenBars = windowDates.mapIndexed { idx, dateStr ->
                    val label = formatAxisDayLabel(dateStr, window.windowDays, idx)
                    val metrics = rollupByDate[dateStr]
                    val durationMs = when {
                        metrics == null -> 0L
                        metrics.totalAppForegroundMs > 0L -> metrics.totalAppForegroundMs
                        else -> metrics.totalScreenOnMs
                    }.coerceAtLeast(0L)
                    WeeklyBarDayItem(
                        localDate = dateStr,
                        shortLabel = label,
                        durationMs = durationMs
                    )
                }

                val selectedPoint = report.dailyPoints.firstOrNull { it.localDate == effectiveSelected }

                WeeklyTrendsUiState(
                    windowDays = window.windowDays,
                    dateRangeLabel = "${window.currentStart} – ${window.todayDate}",
                    selectedDate = effectiveSelected,
                    report = report,
                    sleepBars = sleepBars,
                    screenBars = screenBars,
                    selectedDayPoint = selectedPoint
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = WeeklyTrendsUiState()
        )

    fun selectWindowDays(days: Int) {
        if (days != 7 && days != 14) return
        windowDaysFlow.value = days
    }

    fun selectDate(localDate: String) {
        selectedDateOverrideFlow.value = localDate
    }

    private fun buildWindowDates(startDate: String, count: Int): List<String> {
        val start = LocalDate.parse(startDate)
        return List(count) { offset ->
            start.plusDays(offset.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
        }
    }

    private fun formatAxisDayLabel(
        dateStr: String,
        windowDays: Int,
        index: Int
    ): String {
        val localDate = LocalDate.parse(dateStr)
        return if (windowDays <= 7) {
            localDate.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
        } else {
            if (index % 2 == 0 || index == windowDays - 1) {
                localDate.dayOfMonth.toString()
            } else {
                ""
            }
        }
    }
}
