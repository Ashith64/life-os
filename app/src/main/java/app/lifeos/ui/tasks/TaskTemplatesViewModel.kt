package app.lifeos.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.core.db.entity.TaskTemplateEntity
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.tasks.TaskRepository
import app.lifeos.core.time.DayCutoff
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject

data class TaskTemplatesUiState(
    val activeTemplates: List<TaskTemplateEntity> = emptyList(),
    val archivedTemplates: List<TaskTemplateEntity> = emptyList(),
    val showArchived: Boolean = false,
    val taskReminderEnabled: Boolean = false,
    val taskReminderHour: Int = 8,
    val taskReminderMinute: Int = 0
)

@HiltViewModel
class TaskTemplatesViewModel @Inject constructor(
    private val taskRepository: TaskRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val taskReminderScheduler: app.lifeos.features.tasks.TaskReminderScheduler
) : ViewModel() {

    private val showArchivedFlow = MutableStateFlow(false)

    val uiState: StateFlow<TaskTemplatesUiState> = combine(
        taskRepository.observeAllTemplates(),
        showArchivedFlow,
        preferencesRepository.preferences
    ) { templates, showArchived, prefs ->
        val (archived, active) = templates.partition { it.archived }
        TaskTemplatesUiState(
            activeTemplates = active,
            archivedTemplates = archived,
            showArchived = showArchived,
            taskReminderEnabled = prefs.taskReminderEnabled,
            taskReminderHour = prefs.taskReminderHour,
            taskReminderMinute = prefs.taskReminderMinute
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = TaskTemplatesUiState()
    )

    fun setShowArchived(show: Boolean) {
        showArchivedFlow.value = show
    }

    fun setReminderEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            preferencesRepository.setTaskReminder(
                enabled = enabled,
                hour = prefs.taskReminderHour,
                minute = prefs.taskReminderMinute
            )
            taskReminderScheduler.scheduleDaily(
                enabled = enabled,
                hour = prefs.taskReminderHour,
                minute = prefs.taskReminderMinute
            )
        }
    }

    fun setReminderTime(hour: Int, minute: Int) {
        viewModelScope.launch {
            val cleanHour = hour.coerceIn(0, 23)
            val cleanMinute = minute.coerceIn(0, 59)
            preferencesRepository.setTaskReminder(
                enabled = true,
                hour = cleanHour,
                minute = cleanMinute
            )
            taskReminderScheduler.scheduleDaily(
                enabled = true,
                hour = cleanHour,
                minute = cleanMinute
            )
        }
    }

    fun createTemplate(
        title: String,
        recurrence: String,
        activeTo: String? = null
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return

        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            val nowMs = System.currentTimeMillis()
            val tzOffsetMin = ZoneId.systemDefault().rules.getOffset(
                java.time.Instant.ofEpochMilli(nowMs)
            ).totalSeconds / 60
            val today = DayCutoff.deriveLocalDate(nowMs, tzOffsetMin, prefs.dayCutoffHour)

            taskRepository.createTemplate(
                title = cleanTitle,
                recurrence = recurrence,
                activeFrom = today,
                activeTo = activeTo?.trim()?.ifEmpty { null }
            )
            // Idempotently generate today's instance for the newly added template.
            taskRepository.ensureDayGenerated(today)
        }
    }

    fun updateTemplate(
        template: TaskTemplateEntity,
        newTitle: String,
        newRecurrence: String,
        newActiveTo: String? = null
    ) {
        val cleanTitle = newTitle.trim()
        if (cleanTitle.isEmpty()) return

        viewModelScope.launch {
            taskRepository.updateTemplate(
                template.copy(
                    title = cleanTitle,
                    recurrence = newRecurrence,
                    activeTo = newActiveTo?.trim()?.ifEmpty { null }
                )
            )
        }
    }

    fun setArchived(template: TaskTemplateEntity, archived: Boolean) {
        viewModelScope.launch {
            taskRepository.setTemplateArchived(template, archived)
        }
    }

    fun moveTemplate(templateId: Long, moveUp: Boolean) {
        viewModelScope.launch {
            taskRepository.moveTemplate(templateId, moveUp)
        }
    }
}
