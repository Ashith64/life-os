package app.lifeos.ui.websites

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.core.permissions.DeviceHealthChecker
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.rollups.DailyRollupRepository
import app.lifeos.core.time.DayCutoff
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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

data class WebVisitBarDayItem(
    val localDate: String,
    val shortLabel: String,
    val visitCount: Int
)

data class DomainDisplayItem(
    val domain: String,
    val visitCount: Int,
    val shareFraction: Float
)

data class WebsitesUiState(
    val todayDate: String = "",
    val selectedDate: String = "",
    val isAccessibilityEnabled: Boolean = false,
    val isWebStreamEnabled: Boolean = true,
    val totalVisits: Int = 0,
    val urlUnavailableCount: Int = 0,
    val weeklyBars: List<WebVisitBarDayItem> = emptyList(),
    val topDomains: List<DomainDisplayItem> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WebsitesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dailyRollupRepository: DailyRollupRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val isAccessibilityEnabledFlow = MutableStateFlow(
        DeviceHealthChecker.isAccessibilityServiceEnabled(context)
    )
    private val selectedDateOverrideFlow = MutableStateFlow<String?>(null)

    private val dateWindowFlow = preferencesRepository.preferences
        .map { prefs ->
            val nowMs = System.currentTimeMillis()
            val tzOffsetMin = ZoneId.systemDefault().rules
                .getOffset(Instant.ofEpochMilli(nowMs))
                .totalSeconds / 60
            val today = DayCutoff.deriveLocalDate(nowMs, tzOffsetMin, prefs.dayCutoffHour)
            val start = LocalDate.parse(today)
                .minusDays(6L)
                .format(DateTimeFormatter.ISO_LOCAL_DATE)
            start to today
        }
        .distinctUntilChanged()

    private val webStreamEnabledFlow = preferencesRepository.preferences
        .map { it.webEnabled }
        .distinctUntilChanged()

    val uiState: StateFlow<WebsitesUiState> = dateWindowFlow
        .flatMapLatest { (startDate, todayDate) ->
            combine(
                dailyRollupRepository.observeRollupsInRange(startDate, todayDate),
                selectedDateOverrideFlow,
                isAccessibilityEnabledFlow,
                webStreamEnabledFlow
            ) { rollups, selectedOverride, isAccessibilityEnabled, isWebStreamEnabled ->
                val rollupByDate = rollups.associateBy { it.localDate }
                val windowDates = buildWindowDates(startDate, 7)
                val effectiveSelected = selectedOverride
                    ?.takeIf { it in windowDates }
                    ?: todayDate

                val weeklyBars = windowDates.map { dateStr ->
                    val localDate = LocalDate.parse(dateStr)
                    val shortDay = localDate.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
                    WebVisitBarDayItem(
                        localDate = dateStr,
                        shortLabel = shortDay,
                        visitCount = rollupByDate[dateStr]?.webVisitCount ?: 0
                    )
                }

                val selectedRollup = rollupByDate[effectiveSelected]
                val rawDomains = selectedRollup?.topDomains.orEmpty()
                val maxVisits = rawDomains.maxOfOrNull { it.visitCount }?.coerceAtLeast(1) ?: 1

                val topDomains = rawDomains.map { summary ->
                    DomainDisplayItem(
                        domain = summary.domain,
                        visitCount = summary.visitCount,
                        shareFraction = (summary.visitCount.toFloat() / maxVisits.toFloat())
                            .coerceIn(0f, 1f)
                    )
                }

                WebsitesUiState(
                    todayDate = todayDate,
                    selectedDate = effectiveSelected,
                    isAccessibilityEnabled = isAccessibilityEnabled,
                    isWebStreamEnabled = isWebStreamEnabled,
                    totalVisits = selectedRollup?.webVisitCount ?: 0,
                    urlUnavailableCount = selectedRollup?.webUnavailableCount ?: 0,
                    weeklyBars = weeklyBars,
                    topDomains = topDomains
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = WebsitesUiState()
        )

    fun selectDate(localDate: String) {
        selectedDateOverrideFlow.value = localDate
    }

    fun refreshReadiness() {
        isAccessibilityEnabledFlow.value = DeviceHealthChecker.isAccessibilityServiceEnabled(context)
    }

    fun onResumeCheck() {
        refreshReadiness()
    }

    private fun buildWindowDates(startDate: String, count: Int): List<String> {
        val start = LocalDate.parse(startDate)
        return List(count) { offset ->
            start.plusDays(offset.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
        }
    }
}
