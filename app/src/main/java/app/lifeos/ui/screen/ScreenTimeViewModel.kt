package app.lifeos.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.collectors.usage.UsageStatsReader
import app.lifeos.collectors.usage.UsageWorkScheduler
import app.lifeos.core.apps.AppMetadataResolver
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.rollups.DailyRollupMetrics
import app.lifeos.core.rollups.DailyRollupRepository
import app.lifeos.core.time.DayCutoff
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

data class AppUsageDisplayItem(
    val packageName: String,
    val displayLabel: String,
    val durationMs: Long,
    val sessionCount: Int,
    val shareFraction: Float
)

data class ScreenTimeUiState(
    val todayDate: String = "",
    val selectedDate: String = "",
    val hasUsageAccess: Boolean = false,
    val totalAppForegroundMs: Long = 0L,
    val totalScreenOnMs: Long = 0L,
    val unlockCount: Int = 0,
    val weeklyBars: List<WeeklyBarDayItem> = emptyList(),
    val topApps: List<AppUsageDisplayItem> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ScreenTimeViewModel @Inject constructor(
    private val dailyRollupRepository: DailyRollupRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val usageStatsReader: UsageStatsReader,
    private val usageWorkScheduler: UsageWorkScheduler,
    private val appMetadataResolver: AppMetadataResolver
) : ViewModel() {

    private val hasUsageAccessFlow = MutableStateFlow(usageStatsReader.hasUsageAccess())
    private val selectedDateOverrideFlow = MutableStateFlow<String?>(null)
    private val resolvedLabelsFlow = MutableStateFlow<Map<String, String>>(emptyMap())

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

    val uiState: StateFlow<ScreenTimeUiState> = dateWindowFlow
        .flatMapLatest { (startDate, todayDate) ->
            combine(
                dailyRollupRepository.observeRollupsInRange(startDate, todayDate)
                    .onEach { rollups -> prefetchAppLabels(rollups) },
                selectedDateOverrideFlow,
                hasUsageAccessFlow,
                resolvedLabelsFlow
            ) { rollups, selectedOverride, hasUsageAccess, labelMap ->
                val rollupByDate = rollups.associateBy { it.localDate }
                val windowDates = buildWindowDates(startDate, 7)
                val effectiveSelected = selectedOverride
                    ?.takeIf { it in windowDates }
                    ?: todayDate

                val weeklyBars = windowDates.map { dateStr ->
                    val localDate = LocalDate.parse(dateStr)
                    val shortDay = localDate.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
                    WeeklyBarDayItem(
                        localDate = dateStr,
                        shortLabel = shortDay,
                        durationMs = rollupByDate[dateStr]?.totalAppForegroundMs ?: 0L
                    )
                }

                val selectedRollup = rollupByDate[effectiveSelected]
                val rawTopApps = selectedRollup?.topApps.orEmpty()
                val maxAppDuration = rawTopApps.maxOfOrNull { it.durationMs }?.coerceAtLeast(1L) ?: 1L

                val topApps = rawTopApps.map { app ->
                    AppUsageDisplayItem(
                        packageName = app.packageName,
                        displayLabel = labelMap[app.packageName] ?: app.packageName,
                        durationMs = app.durationMs,
                        sessionCount = app.sessionCount,
                        shareFraction = (app.durationMs.toFloat() / maxAppDuration.toFloat())
                            .coerceIn(0f, 1f)
                    )
                }

                ScreenTimeUiState(
                    todayDate = todayDate,
                    selectedDate = effectiveSelected,
                    hasUsageAccess = hasUsageAccess,
                    totalAppForegroundMs = selectedRollup?.totalAppForegroundMs ?: 0L,
                    totalScreenOnMs = selectedRollup?.totalScreenOnMs ?: 0L,
                    unlockCount = selectedRollup?.unlockCount ?: 0,
                    weeklyBars = weeklyBars,
                    topApps = topApps
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ScreenTimeUiState()
        )

    fun selectDate(localDate: String) {
        selectedDateOverrideFlow.value = localDate
    }

    fun onResumeCheck() {
        val granted = usageStatsReader.hasUsageAccess()
        val previouslyGranted = hasUsageAccessFlow.value
        hasUsageAccessFlow.value = granted
        if (granted && !previouslyGranted) {
            usageWorkScheduler.enqueueImmediateCatchUp()
        }
    }

    fun refreshNow() {
        hasUsageAccessFlow.value = usageStatsReader.hasUsageAccess()
        usageWorkScheduler.enqueueImmediateCatchUp()
    }

    private fun prefetchAppLabels(rollups: List<DailyRollupMetrics>) {
        val missingPackages = rollups
            .asSequence()
            .flatMap { it.topApps.asSequence() }
            .map { it.packageName }
            .filter { it.isNotBlank() && it !in resolvedLabelsFlow.value }
            .distinct()
            .toList()

        if (missingPackages.isEmpty()) return

        viewModelScope.launch {
            val newlyResolved = appMetadataResolver.resolveLabels(missingPackages)
            if (newlyResolved.isNotEmpty()) {
                resolvedLabelsFlow.value = resolvedLabelsFlow.value + newlyResolved
            }
        }
    }

    private fun buildWindowDates(startDate: String, count: Int): List<String> {
        val start = LocalDate.parse(startDate)
        return List(count) { offset ->
            start.plusDays(offset.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
        }
    }
}
