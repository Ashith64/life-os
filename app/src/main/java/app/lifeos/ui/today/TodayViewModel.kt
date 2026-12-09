package app.lifeos.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.core.checkins.CheckInRecord
import app.lifeos.core.checkins.CheckInRepository
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.prefs.UserPreferences
import app.lifeos.core.prefs.UserPreferencesRepository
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

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(
    private val taskRepository: TaskRepository,
    private val checkInRepository: CheckInRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val dayMirrorRegenerator: DayMirrorRegenerator
) : ViewModel() {

    private val checkInDraft = MutableStateFlow(CheckInDraft())

    private val logicalDatePairFlow = preferencesRepository.preferences
        .map { prefs ->
            val nowMs = System.currentTimeMillis()
            val tzOffsetMin = ZoneId.systemDefault().rules.getOffset(
                Instant.ofEpochMilli(nowMs)
            ).totalSeconds / 60
            val today = DayCutoff.deriveLocalDate(nowMs, tzOffsetMin, prefs.dayCutoffHour)
            val yesterday = LocalDate.parse(today)
                .minusDays(1)
                .format(DateTimeFormatter.ISO_LOCAL_DATE)
            today to yesterday
        }
        .distinctUntilChanged()
        .onEach { (today, yesterday) ->
            taskRepository.ensureDayGenerated(today)
            dayMirrorRegenerator.regenerateDay(today)
            dayMirrorRegenerator.regenerateDay(yesterday)
        }

    val uiState: StateFlow<TodayUiState> = logicalDatePairFlow
        .flatMapLatest { (today, yesterday) ->
            combine(
                taskRepository.observeInstancesForDate(today),
                taskRepository.observeMissedForDate(yesterday),
                checkInRepository.observeCheckInsForDate(today),
                checkInDraft,
                preferencesRepository.preferences
            ) { todayTasks, missedYesterday, checkIns, draft, prefs ->
                val (syncText, hasError) = formatDriveSyncStatus(prefs)
                TodayUiState(
                    todayDate = today,
                    yesterdayDate = yesterday,
                    todayTasks = todayTasks,
                    missedYesterdayTasks = missedYesterday,
                    todayCheckIns = checkIns,
                    selectedMood = draft.mood,
                    selectedEnergy = draft.energy,
                    selectedStress = draft.stress,
                    selectedTags = draft.tags,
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
            dayMirrorRegenerator.regenerateDay(today)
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
            dayMirrorRegenerator.regenerateDay(today)
        }
    }

    fun deleteExtraTask(id: Long) {
        val today = uiState.value.todayDate
        if (today.isEmpty()) return

        viewModelScope.launch {
            taskRepository.deleteInstance(id)
            dayMirrorRegenerator.regenerateDay(today)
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
            dayMirrorRegenerator.regenerateDay(localDate)
        }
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
            DateTimeFormatter.ofPattern("dd MMM, HH:mm", Locale.US)
    }
}
