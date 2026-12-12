package app.lifeos.ui.journal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.core.db.entity.JournalQuestionEntity
import app.lifeos.core.journal.JournalRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class JournalQuestionsUiState(
    val activeQuestions: List<JournalQuestionEntity> = emptyList(),
    val inactiveQuestions: List<JournalQuestionEntity> = emptyList(),
    val showInactive: Boolean = false
)

@HiltViewModel
class JournalQuestionsViewModel @Inject constructor(
    private val journalRepository: JournalRepository
) : ViewModel() {

    private val showInactiveFlow = MutableStateFlow(false)

    val uiState: StateFlow<JournalQuestionsUiState> = combine(
        journalRepository.observeAllQuestions(),
        showInactiveFlow
    ) { questions, showInactive ->
        val (active, inactive) = questions.partition { it.active }
        JournalQuestionsUiState(
            activeQuestions = active,
            inactiveQuestions = inactive,
            showInactive = showInactive
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = JournalQuestionsUiState()
    )

    fun setShowInactive(show: Boolean) {
        showInactiveFlow.value = show
    }

    fun createQuestion(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            journalRepository.createQuestion(clean)
        }
    }

    fun updateQuestion(question: JournalQuestionEntity, newText: String) {
        val clean = newText.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            journalRepository.updateQuestionText(question, clean)
        }
    }

    fun setActive(question: JournalQuestionEntity, active: Boolean) {
        viewModelScope.launch {
            journalRepository.setQuestionActive(question, active)
        }
    }

    fun moveQuestion(questionId: Long, moveUp: Boolean) {
        viewModelScope.launch {
            journalRepository.moveQuestion(questionId, moveUp)
        }
    }

    fun reorderQuestions(orderedIds: List<Long>) {
        viewModelScope.launch {
            journalRepository.reorderQuestions(orderedIds)
        }
    }
}
