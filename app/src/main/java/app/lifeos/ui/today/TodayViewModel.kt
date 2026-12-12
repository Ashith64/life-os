package app.lifeos.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.core.checkins.CheckInRecord
import app.lifeos.core.checkins.CheckInRepository
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.prefs.UserPreferences
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.rollups.DailyRollupMetrics
import app.lifeos.core.rollups.DailyRollupRepository
import app.lifeos.core.rollups.WeeklyTrendsCalculator
import app.lifeos.core.rollups.WeeklyTrendsReport
import app.lifeos.core.tasks.TaskRepository
import app.lifeos.core.time.DayCutoff
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

data class TodayUiState(
    val todayDate: String = "",
    val yesterdayDate: String = "",
    val glance: TodayGlanceMetrics = TodayGlanceMetrics(),
    val weeklyTrendsPreview: WeeklyTrendsReport = WeeklyTrendsCalculator.compute(emptyList()),
    val todayTasks: List<TaskInstanceEntity> = emptyList(),
    val missedYesterdayTasks: List<TaskInstanceEntity> = emptyList(),
    val todayCheckIns: List<CheckInRecord> = emptyList(),
    val selectedMood: Int? = null,
    val selectedEnergy: Int? = null,
    val selectedStress: Int? = null,
    val selectedTags: Set<String> = emptySet(),
    val availableTags: List<String> = DEFAULT_TAGS,
    val driveSyncStatusText: String? = null,
    val driveSyncHasError: Boolean = false
) {
    val canSubmitCheckIn: Boolean
        get() = selectedMood != null || selectedEnergy != null || selectedStress != null

    companion object {
        val DEFAULT_TAGS: List<String> = listOf(
            "work",
            "focus",
            "rest",
            "social",
            "exercise",
            "health"
        )
    }
}

private data class CheckInDraft(
    val mood: Int? = null,
    val energy: Int? = null,
    val stress: Int? = null,
    val tags: Set<String> = emptySet()
)

private data class LogicalDateWindow(
    val today: String,
    val yesterday: String,
    val weekStart: String
)

private data class TodayInteractiveData(
    val todayTasks: List<TaskInstanceEntity>,
    val missedYesterday: List<TaskInstanceEntity>,
    val checkIns: List<CheckInRecord>,
    val draft: CheckInDraft
)

private data class TodayAnalyticsData(
    val todayRollup: DailyRollupMetrics?,
    val weekRollups: List<DailyRollupMetrics>,
    val prefs: UserPreferences
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(
    private val taskRepository: TaskRepository,
    private val checkInRepository: CheckInRepository,
    private val dailyRollupRepository: DailyRollupRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val checkInDraft = MutableStateFlow(CheckInDraft())

    private val logicalDateWindowFlow = preferencesRepository.preferences
        .map { prefs ->
            val nowMs = System.currentTimeMillis()
            val tzOffsetMin = ZoneId.systemDefault().rules.getOffset(
                Instant.ofEpochMilli(nowMs)
            ).totalSeconds / 60
            val today = DayCutoff.deriveLocalDate(nowMs, tzOffsetMin, prefs.dayCutoffHour)
            val parsedToday = LocalDate.parse(today)
            val yesterday = parsedToday.minusDays(1L).format(DateTimeFormatter.ISO_LOCAL_DATE)
            val weekStart = parsedToday.minusDays(6L).format(DateTimeFormatter.ISO_LOCAL_DATE)
            LogicalDateWindow(
                today = today,
                yesterday = yesterday,
                weekStart = weekStart
            )
        }
        .distinctUntilChanged()
        .onEach { window ->
            taskRepository.ensureDayGenerated(window.today)
            dailyRollupRepository.rebuildDay(window.today, regenerateMirror = true)
            dailyRollupRepository.rebuildDay(window.yesterday, regenerateMirror = true)
        }

    val uiState: StateFlow<TodayUiState> = logicalDateWindowFlow
        .flatMapLatest { window ->
            val interactiveFlow = combine(
                taskRepository.observeInstancesForDate(window.today),
                taskRepository.observeMissedForDate(window.yesterday),
                checkInRepository.observeCheckInsForDate(window.today),
                checkInDraft
            ) { todayTasks, missedYesterday, checkIns, draft ->
                TodayInteractiveData(
                    todayTasks = todayTasks,
                    missedYesterday = missedYesterday,
                    checkIns = checkIns,
                    draft = draft
                )
            }

            val analyticsFlow = combine(
                dailyRollupRepository.observeRollup(window.today),
                dailyRollupRepository.observeRollupsInRange(window.weekStart, window.today),
                preferencesRepository.preferences
            ) { todayRollup, weekRollups, prefs ->
                TodayAnalyticsData(
                    todayRollup = todayRollup,
                    weekRollups = weekRollups,
                    prefs = prefs
                )
            }

            combine(interactiveFlow, analyticsFlow) { interactive, analytics ->
                val (syncText, hasError) = formatDriveSyncStatus(analytics.prefs)
                val glance = buildGlanceMetrics(analytics.todayRollup)
                val weeklyPreview = WeeklyTrendsCalculator.compute(
                    currentWindowRollups = analytics.weekRollups,
                    windowDays = 7
                )

                TodayUiState(
                    todayDate = window.today,
                    yesterdayDate = window.yesterday,
                    glance = glance,
                    weeklyTrendsPreview = weeklyPreview,
                    todayTasks = interactive.todayTasks,
                    missedYesterdayTasks = interactive.missedYesterday,
                    todayCheckIns = interactive.checkIns,
                    selectedMood = interactive.draft.mood,
                    selectedEnergy = interactive.draft.energy,
                    selectedStress = interactive.draft.stress,
                    selectedTags = interactive.draft.tags,
                    driveSyncStatusText = syncText,
                    driveSyncHasError = hasError
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = TodayUiState()
        )

    fun toggleTask(instance: TaskInstanceEntity) {
        val today = uiState.value.todayDate
        if (today.isEmpty()) return

        viewModelScope.launch {
            taskRepository.toggleTaskCompletion(
                instance = instance,
                completedTs = System.currentTimeMillis(),
                logicalDate = today
            )
            dailyRollupRepository.rebuildDay(today, regenerateMirror = true)
        }
    }

    fun addExtraTask(title: String) {
        val clean = title.trim()
        val today = uiState.value.todayDate
        if (clean.isEmpty() || today.isEmpty()) return

        viewModelScope.launch {
            taskRepository.addExtraTask(
                title = clean,
                logicalDate = today,
                carryOver = true
            )
            dailyRollupRepository.rebuildDay(today, regenerateMirror = true)
        }
    }

    fun deleteExtraTask(id: Long) {
        val today = uiState.value.todayDate
        if (today.isEmpty()) return

        viewModelScope.launch {
            taskRepository.deleteInstance(id)
            dailyRollupRepository.rebuildDay(today, regenerateMirror = true)
        }
    }

    fun selectMood(value: Int) {
        checkInDraft.update { current ->
            current.copy(mood = if (current.mood == value) null else value)
        }
    }

    fun selectEnergy(value: Int) {
        checkInDraft.update { current ->
            current.copy(energy = if (current.energy == value) null else value)
        }
    }

    fun selectStress(value: Int) {
        checkInDraft.update { current ->
            current.copy(stress = if (current.stress == value) null else value)
        }
    }

    fun toggleTag(tag: String) {
        checkInDraft.update { current ->
            val updated = if (tag in current.tags) current.tags - tag else current.tags + tag
            current.copy(tags = updated)
        }
    }

    fun submitCheckIn() {
        val draft = checkInDraft.value
        if (draft.mood == null && draft.energy == null && draft.stress == null) return

        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            val localDate = checkInRepository.logCheckIn(
                mood = draft.mood,
                energy = draft.energy,
                stress = draft.stress,
                tags = draft.tags.toList(),
                cutoffHour = prefs.dayCutoffHour
            )
            checkInDraft.value = CheckInDraft()
            dailyRollupRepository.rebuildDay(localDate, regenerateMirror = true)
        }
    }

    private fun buildGlanceMetrics(rollup: DailyRollupMetrics?): TodayGlanceMetrics {
        if (rollup == null) return TodayGlanceMetrics()

        val sleepDurationMs = rollup.sleepDurationMs?.takeIf { it > 0L }
        val sleepFormatted = sleepDurationMs?.let {
            WeeklyTrendsCalculator.formatDurationMs(it)
        } ?: "—"
        val sleepVerified = rollup.sleepVerified == true
        val sleepSubtitle = when {
            sleepDurationMs == null -> "No sleep logged"
            rollup.sleepBedTs != null && rollup.sleepWakeTs != null -> {
                val zone = ZoneId.systemDefault()
                val bed = Instant.ofEpochMilli(rollup.sleepBedTs).atZone(zone).format(AMPM_TIME_FORMATTER)
                val wake = Instant.ofEpochMilli(rollup.sleepWakeTs).atZone(zone).format(AMPM_TIME_FORMATTER)
                "$bed -> $wake"
            }
            sleepVerified -> "Verified"
            else -> "Estimate"
        }

        val effectiveScreenMs = if (rollup.totalAppForegroundMs > 0L) {
            rollup.totalAppForegroundMs
        } else {
            rollup.totalScreenOnMs
        }
        val screenFormatted = WeeklyTrendsCalculator.formatDurationMs(effectiveScreenMs)
        val unlocks = rollup.unlockCount
        val screenSubtitle = "$unlocks ${if (unlocks == 1) "unlock" else "unlocks"}"

        val tasksDone = rollup.tasksDone + rollup.tasksDoneLate
        val tasksTotal = tasksDone + rollup.tasksOpen + rollup.tasksMissed

        val moodEnergyParts = buildList {
            rollup.avgMood?.let { add(String.format(Locale.US, "M%.1f", it)) }
            rollup.avgEnergy?.let { add(String.format(Locale.US, "E%.1f", it)) }
            if (isEmpty()) {
                rollup.avgStress?.let { add(String.format(Locale.US, "S%.1f", it)) }
            }
        }
        val moodEnergySummary = if (moodEnergyParts.isNotEmpty()) {
            moodEnergyParts.joinToString(" ")
        } else {
            "—"
        }

        return TodayGlanceMetrics(
            sleepDurationFormatted = sleepFormatted,
            sleepSubtitle = sleepSubtitle,
            sleepVerified = sleepVerified,
            screenTimeFormatted = screenFormatted,
            screenSubtitle = screenSubtitle,
            tasksDoneCount = tasksDone,
            tasksTotalCount = tasksTotal,
            moodEnergySummary = moodEnergySummary,
            checkInCount = rollup.checkInCount,
            stepCount = rollup.stepCount
        )
    }

    private fun formatDriveSyncStatus(prefs: UserPreferences): Pair<String?, Boolean> {
        val error = prefs.lastDriveSyncError
        if (!error.isNullOrBlank()) {
            return "Drive backup issue: $error" to true
        }
        val lastSyncTs = prefs.lastDriveSyncTs
        return when {
            prefs.driveConnected && lastSyncTs != null && lastSyncTs > 0L -> {
                val formatted = Instant.ofEpochMilli(lastSyncTs)
                    .atZone(ZoneId.systemDefault())
                    .format(SYNC_TIME_FORMATTER)
                "Drive backup • $formatted" to false
            }

            prefs.driveConnected -> {
                "Drive connected • Waiting for first backup" to false
            }

            else -> {
                "Drive backup off" to false
            }
        }
    }

    private companion object {
        val SYNC_TIME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("MM/dd, h:mm a", Locale.US)
        val AMPM_TIME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    }
}
