package app.lifeos.ui.journal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.core.db.entity.JournalQuestionEntity
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.journal.JournalAnswerCodec
import app.lifeos.core.journal.JournalAnswerSnapshot
import app.lifeos.core.journal.JournalRepository
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.time.DayCutoff
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class HistoricalAnswerItem(
    val questionId: String,
    val questionText: String,
    val answer: String
)

data class JournalUiState(
    val selectedDate: String = "",
    val todayDate: String = "",
    val activeQuestions: List<JournalQuestionEntity> = emptyList(),
    val draftAnswers: Map<Long, String> = emptyMap(),
    val historicalAnswers: List<HistoricalAnswerItem> = emptyList(),
    val freeText: String = "",
    val mood: Int? = null,
    val isSaving: Boolean = false,
    val statusMessage: String? = null
) {
    val isToday: Boolean
        get() = selectedDate.isNotEmpty() && selectedDate == todayDate
}

private data class JournalDraftState(
    val loadedDate: String = "",
    val answers: Map<Long, String> = emptyMap(),
    val freeText: String = "",
    val mood: Int? = null,
    val isSaving: Boolean = false,
    val statusMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class JournalViewModel @Inject constructor(
    private val journalRepository: JournalRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val dayMirrorRegenerator: DayMirrorRegenerator
) : ViewModel() {

    private val todayDateFlow = MutableStateFlow("")
    private val selectedDateFlow = MutableStateFlow("")
    private val draftFlow = MutableStateFlow(JournalDraftState())

    init {
        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            val today = computeLogicalToday(prefs.dayCutoffHour)
            todayDateFlow.value = today
            selectDate(today)
        }
    }

    val uiState: StateFlow<JournalUiState> = selectedDateFlow
        .flatMapLatest { selectedDate ->
            combine(
                journalRepository.observeActiveQuestions(),
                journalRepository.observeEntryForDate(selectedDate),
                todayDateFlow,
                draftFlow
            ) { activeQuestions, savedEntry, todayDate, draft ->
                val activeIds = activeQuestions.mapTo(mutableSetOf()) { it.id.toString() }
                val savedSnapshots: Map<String, JournalAnswerSnapshot> = savedEntry?.let {
                    JournalAnswerCodec.decode(it.answers)
                }.orEmpty()

                val historicalAnswers = savedSnapshots
                    .filterKeys { key -> key !in activeIds }
                    .entries
                    .sortedBy { it.key }
                    .map { (key, snap) ->
                        HistoricalAnswerItem(
                            questionId = key,
                            questionText = snap.questionText,
                            answer = snap.answer
                        )
                    }

                JournalUiState(
                    selectedDate = selectedDate,
                    todayDate = todayDate,
                    activeQuestions = activeQuestions,
                    draftAnswers = draft.answers,
                    historicalAnswers = historicalAnswers,
                    freeText = draft.freeText,
                    mood = draft.mood,
                    isSaving = draft.isSaving,
                    statusMessage = draft.statusMessage
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = JournalUiState()
        )

    fun selectPreviousDay() {
        val current = selectedDateFlow.value
        if (current.isEmpty()) return
        val prev = LocalDate.parse(current).minusDays(1).format(DateTimeFormatter.ISO_LOCAL_DATE)
        selectDate(prev)
    }

    fun selectNextDay() {
        val current = selectedDateFlow.value
        val today = todayDateFlow.value
        if (current.isEmpty() || current >= today) return
        val next = LocalDate.parse(current).plusDays(1).format(DateTimeFormatter.ISO_LOCAL_DATE)
        selectDate(next)
    }

    fun selectToday() {
        val today = todayDateFlow.value
        if (today.isNotEmpty()) {
            selectDate(today)
        }
    }

    fun onAnswerChanged(questionId: Long, value: String) {
        draftFlow.update { current ->
            current.copy(
                answers = current.answers + (questionId to value),
                statusMessage = null
            )
        }
    }

    fun onFreeTextChanged(value: String) {
        draftFlow.update { current ->
            current.copy(
                freeText = value,
                statusMessage = null
            )
        }
    }

    fun onSelectMood(value: Int) {
        draftFlow.update { current ->
            current.copy(
                mood = if (current.mood == value) null else value,
                statusMessage = null
            )
        }
    }

    fun saveEntry() {
        val date = selectedDateFlow.value
        if (date.isEmpty()) return

        val state = uiState.value
        val draft = draftFlow.value

        viewModelScope.launch {
            draftFlow.update { it.copy(isSaving = true, statusMessage = null) }
            val activeAnswersPayload = state.activeQuestions.associate { question ->
                question.id to (question.text to (draft.answers[question.id].orEmpty()))
            }

            journalRepository.saveEntry(
                localDate = date,
                activeQuestionAnswers = activeAnswersPayload,
                freeText = draft.freeText,
                mood = draft.mood
            )
            dayMirrorRegenerator.regenerateDay(date)

            draftFlow.update {
                it.copy(
                    isSaving = false,
                    statusMessage = "Saved for $date"
                )
            }
        }
    }

    private fun selectDate(localDate: String) {
        selectedDateFlow.value = localDate
        viewModelScope.launch {
            val entry = journalRepository.getEntryForDate(localDate)
            val parsedSnapshots = entry?.let { JournalAnswerCodec.decode(it.answers) }.orEmpty()
            val mappedAnswers = buildMap<Long, String> {
                for ((key, snapshot) in parsedSnapshots) {
                    key.toLongOrNull()?.let { id -> put(id, snapshot.answer) }
                }
            }
            draftFlow.value = JournalDraftState(
                loadedDate = localDate,
                answers = mappedAnswers,
                freeText = entry?.freeText.orEmpty(),
                mood = entry?.mood,
                isSaving = false,
                statusMessage = null
            )
        }
    }

    private fun computeLogicalToday(cutoffHour: Int): String {
        val nowMs = System.currentTimeMillis()
        val tzOffsetMin = ZoneId.systemDefault().rules.getOffset(
            Instant.ofEpochMilli(nowMs)
        ).totalSeconds / 60
        return DayCutoff.deriveLocalDate(nowMs, tzOffsetMin, cutoffHour)
    }
}
