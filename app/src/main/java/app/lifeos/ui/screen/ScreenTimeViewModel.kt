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
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.withContext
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
    private val liveTodayUsageFlow = MutableStateFlow<Map<String, Long>>(emptyMap())

    init {
        refreshLiveCurboxUsage()
    }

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
                resolvedLabelsFlow,
                liveTodayUsageFlow
            ) { rollups, selectedOverride, hasUsageAccess, labelMap, liveToday ->
                val rollupByDate = rollups.associateBy { it.localDate }
                val windowDates = buildWindowDates(startDate, 7)
                val effectiveSelected = selectedOverride
                    ?.takeIf { it in windowDates }
                    ?: todayDate

                val liveTodayTotalMs = liveToday.values.sum()
                val weeklyBars = windowDates.map { dateStr ->
                    val localDate = LocalDate.parse(dateStr)
                    val shortDay = localDate.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
                    val barDuration = if (dateStr == todayDate && liveTodayTotalMs > 0L) {
                        liveTodayTotalMs
                    } else {
                        rollupByDate[dateStr]?.totalAppForegroundMs ?: 0L
                    }
                    WeeklyBarDayItem(
                        localDate = dateStr,
                        shortLabel = shortDay,
                        durationMs = barDuration
                    )
                }

                val selectedRollup = rollupByDate[effectiveSelected]
                val useLiveToday = effectiveSelected == todayDate && liveToday.isNotEmpty()
                val rawApps: List<Pair<String, Pair<Long, Int>>> = if (useLiveToday) {
                    val sessionCounts = selectedRollup?.topApps?.associate { it.packageName to it.sessionCount }.orEmpty()
                    liveToday.entries
                        .sortedByDescending { it.value }
                        .map { (pkg, dur) -> pkg to (dur to (sessionCounts[pkg] ?: 1)) }
                } else {
                    selectedRollup?.topApps.orEmpty().map { it.packageName to (it.durationMs to it.sessionCount) }
                }
                val maxAppDuration = rawApps.maxOfOrNull { it.second.first }?.coerceAtLeast(1L) ?: 1L

                val topApps = rawApps.map { (pkg, stats) ->
                    AppUsageDisplayItem(
                        packageName = pkg,
                        displayLabel = labelMap[pkg] ?: pkg,
                        durationMs = stats.first,
                        sessionCount = stats.second,
                        shareFraction = (stats.first.toFloat() / maxAppDuration.toFloat())
                            .coerceIn(0f, 1f)
                    )
                }

                ScreenTimeUiState(
                    todayDate = todayDate,
                    selectedDate = effectiveSelected,
                    hasUsageAccess = hasUsageAccess,
                    totalAppForegroundMs = if (useLiveToday) liveTodayTotalMs else (selectedRollup?.totalAppForegroundMs ?: 0L),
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
        refreshLiveCurboxUsage()
    }

    fun refreshNow() {
        hasUsageAccessFlow.value = usageStatsReader.hasUsageAccess()
        usageWorkScheduler.enqueueImmediateCatchUp()
        refreshLiveCurboxUsage()
    }

    private fun refreshLiveCurboxUsage() {
        viewModelScope.launch {
            val usage = withContext(Dispatchers.IO) {
                val nowMs = System.currentTimeMillis()
                val midnightMs = LocalDate.now()
                    .atStartOfDay(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
                usageStatsReader.queryDailyAppUsageCurbox(midnightMs, nowMs)
            }
            if (usage.isNotEmpty()) {
                liveTodayUsageFlow.value = usage
                val missing = usage.keys.filter { it !in resolvedLabelsFlow.value }
                if (missing.isNotEmpty()) {
                    val labels = appMetadataResolver.resolveLabels(missing)
                    if (labels.isNotEmpty()) {
                        resolvedLabelsFlow.value = resolvedLabelsFlow.value + labels
                    }
                }
            }
        }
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
