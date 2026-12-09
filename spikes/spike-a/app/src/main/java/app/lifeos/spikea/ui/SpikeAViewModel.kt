package app.lifeos.spikea.ui

import app.lifeos.spikea.data.DaySelection
import app.lifeos.spikea.data.UsageEventsDataSource
import app.lifeos.spikea.domain.AnnotatedUsageEvent
import app.lifeos.spikea.domain.DayUsageReport
import app.lifeos.spikea.domain.DigitalWellbeingComparison
import app.lifeos.spikea.domain.SpikeLogFormatter
import app.lifeos.spikea.domain.UsageEventAnalyzer
import app.lifeos.spikea.domain.UsageEventType
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class SpikeATab(val label: String) {
    SUMMARY("Summary"),
    RAW_TIMELINE("Raw Timeline")
}

data class SpikeAUiState(
    val hasUsageAccess: Boolean = false,
    val selectedDay: DaySelection = DaySelection.TODAY,
    val selectedTab: SpikeATab = SpikeATab.SUMMARY,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val report: DayUsageReport? = null,
    val digitalWellbeingInput: String = "",
    val parsedDigitalWellbeingMinutes: Double? = null,
    val comparison: DigitalWellbeingComparison? = null,
    val selectedEventTypeFilter: UsageEventType? = null,
    val packageFilterQuery: String = "",
    val filteredTimeline: List<AnnotatedUsageEvent> = emptyList()
)

class SpikeAViewModel(
    private val dataSource: UsageEventsDataSource,
    private val analyzer: UsageEventAnalyzer = UsageEventAnalyzer(),
    private val formatter: SpikeLogFormatter = SpikeLogFormatter(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() }
) : ViewModel() {

    private val _uiState = MutableStateFlow(SpikeAUiState())
    val uiState: StateFlow<SpikeAUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    fun onResumeCheckPermission() {
        viewModelScope.launch {
            val granted = withContext(ioDispatcher) { dataSource.hasUsageAccess() }
            val previousGranted = _uiState.value.hasUsageAccess
            _uiState.update { it.copy(hasUsageAccess = granted) }
            if (granted && (!previousGranted || _uiState.value.report == null)) {
                loadSelectedDay()
            } else if (!granted) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        report = null,
                        comparison = null,
                        filteredTimeline = emptyList(),
                        errorMessage = null
                    )
                }
            }
        }
    }

    fun selectDay(daySelection: DaySelection) {
        if (_uiState.value.selectedDay == daySelection && _uiState.value.report != null) {
            return
        }
        _uiState.update { it.copy(selectedDay = daySelection) }
        if (_uiState.value.hasUsageAccess) {
            loadSelectedDay()
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val granted = withContext(ioDispatcher) { dataSource.hasUsageAccess() }
            _uiState.update { it.copy(hasUsageAccess = granted) }
            if (granted) {
                loadSelectedDay()
            }
        }
    }

    fun selectTab(tab: SpikeATab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun updateDigitalWellbeingInput(rawInput: String) {
        val parsedMinutes = parseDigitalWellbeingMinutes(rawInput)
        _uiState.update { state ->
            val updatedComparison = state.report?.let { report ->
                analyzer.compareWithDigitalWellbeing(
                    digitalWellbeingMinutes = parsedMinutes,
                    screenOnMs = report.totalScreenOnMs,
                    appForegroundMs = report.totalAppForegroundMs
                )
            }
            state.copy(
                digitalWellbeingInput = rawInput,
                parsedDigitalWellbeingMinutes = parsedMinutes,
                comparison = updatedComparison
            )
        }
    }

    fun selectEventTypeFilter(type: UsageEventType?) {
        _uiState.update { state ->
            val filtered = applyTimelineFilters(
                timeline = state.report?.timeline.orEmpty(),
                typeFilter = type,
                packageQuery = state.packageFilterQuery
            )
            state.copy(
                selectedEventTypeFilter = type,
                filteredTimeline = filtered
            )
        }
    }

    fun updatePackageFilter(query: String) {
        _uiState.update { state ->
            val filtered = applyTimelineFilters(
                timeline = state.report?.timeline.orEmpty(),
                typeFilter = state.selectedEventTypeFilter,
                packageQuery = query
            )
            state.copy(
                packageFilterQuery = query,
                filteredTimeline = filtered
            )
        }
    }

    suspend fun buildClipboardLog(): String? = withContext(defaultDispatcher) {
        val state = _uiState.value
        val report = state.report ?: return@withContext null
        formatter.formatForClipboard(
            dayLabel = state.selectedDay.label,
            report = report,
            comparison = state.comparison,
            filteredTimeline = state.filteredTimeline,
            activeTypeFilter = state.selectedEventTypeFilter,
            activePackageFilter = state.packageFilterQuery
        )
    }

    suspend fun buildFullExportLog(): String? = withContext(defaultDispatcher) {
        val state = _uiState.value
        val report = state.report ?: return@withContext null
        formatter.formatFullExport(
            dayLabel = state.selectedDay.label,
            report = report,
            comparison = state.comparison,
            filteredTimeline = state.filteredTimeline,
            activeTypeFilter = state.selectedEventTypeFilter,
            activePackageFilter = state.packageFilterQuery
        )
    }

    fun suggestedExportFileName(): String {
        val report = _uiState.value.report
        val dateStamp = if (report != null) {
            Instant.ofEpochMilli(report.dayStartMs)
                .atZone(zoneIdProvider())
                .toLocalDate()
                .format(DateTimeFormatter.ISO_LOCAL_DATE)
        } else {
            _uiState.value.selectedDay.label.lowercase(Locale.US)
        }
        return "lifeos_spike_a_$dateStamp.txt"
    }

    private fun loadSelectedDay() {
        loadJob?.cancel()
        val targetDay = _uiState.value.selectedDay
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val fetchResult = dataSource.fetchEvents(targetDay)
                val report = withContext(defaultDispatcher) {
                    analyzer.analyze(
                        events = fetchResult.events,
                        dayStartMs = fetchResult.dayStartMs,
                        dayEndMs = fetchResult.dayEndMs,
                        appLabels = fetchResult.appLabels
                    )
                }
                _uiState.update { state ->
                    val comparison = analyzer.compareWithDigitalWellbeing(
                        digitalWellbeingMinutes = state.parsedDigitalWellbeingMinutes,
                        screenOnMs = report.totalScreenOnMs,
                        appForegroundMs = report.totalAppForegroundMs
                    )
                    val filtered = applyTimelineFilters(
                        timeline = report.timeline,
                        typeFilter = state.selectedEventTypeFilter,
                        packageQuery = state.packageFilterQuery
                    )
                    state.copy(
                        isLoading = false,
                        errorMessage = null,
                        report = report,
                        comparison = comparison,
                        filteredTimeline = filtered
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.message ?: "Failed to read usage events."
                    )
                }
            }
        }
    }

    private fun applyTimelineFilters(
        timeline: List<AnnotatedUsageEvent>,
        typeFilter: UsageEventType?,
        packageQuery: String
    ): List<AnnotatedUsageEvent> {
        val trimmedQuery = packageQuery.trim()
        if (typeFilter == null && trimmedQuery.isEmpty()) {
            return timeline
        }
        return timeline.filter { item ->
            val typeMatches = typeFilter == null || item.event.type == typeFilter
            val pkgMatches = trimmedQuery.isEmpty() ||
                item.event.packageName.contains(trimmedQuery, ignoreCase = true) ||
                (item.event.className?.contains(trimmedQuery, ignoreCase = true) == true)
            typeMatches && pkgMatches
        }
    }

    companion object {
        private val HM_REGEX = Regex(
            pattern = """^(?:(\d+(?:\.\d+)?)\s*h)?\s*(?:(\d+(?:\.\d+)?)\s*m)?$""",
            option = RegexOption.IGNORE_CASE
        )
        private val COLON_REGEX = Regex("""^(\d+):(\d{1,2})$""")

        /**
         * Parses Digital Wellbeing totals entered as:
         * - plain/decimal minutes: "145", "145.5"
         * - hours/minutes text: "2h 25m", "2h", "45m"
         * - H:MM format: "2:25"
         */
        fun parseDigitalWellbeingMinutes(raw: String): Double? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null

            trimmed.toDoubleOrNull()?.let { plainMinutes ->
                return if (plainMinutes >= 0.0 && !plainMinutes.isNaN() && !plainMinutes.isInfinite()) {
                    plainMinutes
                } else {
                    null
                }
            }

            COLON_REGEX.matchEntire(trimmed)?.let { match ->
                val hours = match.groupValues[1].toIntOrNull() ?: return null
                val mins = match.groupValues[2].toIntOrNull() ?: return null
                if (mins in 0..59) {
                    return hours * 60.0 + mins
                }
                return null
            }

            HM_REGEX.matchEntire(trimmed)?.let { match ->
                val hoursGroup = match.groupValues[1]
                val minsGroup = match.groupValues[2]
                if (hoursGroup.isEmpty() && minsGroup.isEmpty()) return null
                val hours = if (hoursGroup.isNotEmpty()) hoursGroup.toDoubleOrNull() ?: return null else 0.0
                val mins = if (minsGroup.isNotEmpty()) minsGroup.toDoubleOrNull() ?: return null else 0.0
                return hours * 60.0 + mins
            }

            return null
        }

        fun factory(dataSource: UsageEventsDataSource): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(SpikeAViewModel::class.java)) {
                        return SpikeAViewModel(dataSource = dataSource) as T
                    }
                    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
    }
}
