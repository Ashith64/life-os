package app.lifeos.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.core.db.entity.TaskTemplateEntity
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.tasks.TaskRepository
import app.lifeos.core.time.DayCutoff
import app.lifeos.features.tasks.TaskReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

data class TaskTemplatesUiState(
    val activeTemplates: List<TaskTemplateEntity> = emptyList(),
    val archivedTemplates: List<TaskTemplateEntity> = emptyList(),
    val showArchived: Boolean = false
)

@HiltViewModel
class TaskTemplatesViewModel @Inject constructor(
    private val taskRepository: TaskRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val taskReminderScheduler: TaskReminderScheduler
) : ViewModel() {

    private val showArchivedFlow = MutableStateFlow(false)

    val uiState: StateFlow<TaskTemplatesUiState> = combine(
        taskRepository.observeAllTemplates(),
        showArchivedFlow
    ) { templates, showArchived ->
        val (archived, active) = templates.partition { it.archived }
        TaskTemplatesUiState(
            activeTemplates = active,
            archivedTemplates = archived,
            showArchived = showArchived
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = TaskTemplatesUiState()
    )

    fun setShowArchived(show: Boolean) {
        showArchivedFlow.value = show
    }

    fun createTemplate(
        title: String,
        recurrence: String,
        reminderEnabled: Boolean = false,
        reminderHour: Int = 8,
        reminderMinute: Int = 0
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return

        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            val nowMs = System.currentTimeMillis()
            val tzOffsetMin = ZoneId.systemDefault().rules.getOffset(
                Instant.ofEpochMilli(nowMs)
            ).totalSeconds / 60
            val today = DayCutoff.deriveLocalDate(nowMs, tzOffsetMin, prefs.dayCutoffHour)

            val id = taskRepository.createTemplate(
                title = cleanTitle,
                recurrence = recurrence,
                activeFrom = today,
                activeTo = null,
                reminderEnabled = reminderEnabled,
                reminderHour = reminderHour,
                reminderMinute = reminderMinute
            )
            taskRepository.ensureDayGenerated(today)
            taskRepository.getTemplateById(id)?.let { created ->
                taskReminderScheduler.scheduleTemplate(created)
            }
        }
    }

    fun updateTemplate(
        template: TaskTemplateEntity,
        newTitle: String,
        newRecurrence: String,
        reminderEnabled: Boolean = template.reminderEnabled,
        reminderHour: Int = template.reminderHour,
        reminderMinute: Int = template.reminderMinute
    ) {
        val cleanTitle = newTitle.trim()
        if (cleanTitle.isEmpty()) return

        viewModelScope.launch {
            val updated = template.copy(
                title = cleanTitle,
                recurrence = newRecurrence,
                activeTo = null,
                reminderEnabled = reminderEnabled,
                reminderHour = reminderHour.coerceIn(0, 23),
                reminderMinute = reminderMinute.coerceIn(0, 59)
            )
            taskRepository.updateTemplate(updated)
            taskReminderScheduler.scheduleTemplate(updated)
        }
    }

    fun setTemplateReminder(
        template: TaskTemplateEntity,
        enabled: Boolean,
        hour: Int,
        minute: Int
    ) {
        viewModelScope.launch {
            val updated = template.copy(
                reminderEnabled = enabled,
                reminderHour = hour.coerceIn(0, 23),
                reminderMinute = minute.coerceIn(0, 59)
            )
            taskRepository.updateTemplate(updated)
            taskReminderScheduler.scheduleTemplate(updated)
        }
    }

    fun setArchived(template: TaskTemplateEntity, archived: Boolean) {
        viewModelScope.launch {
            taskRepository.setTemplateArchived(template, archived)
            taskReminderScheduler.scheduleTemplate(template.copy(archived = archived))
        }
    }

    fun reorderTemplates(orderedIds: List<Long>) {
        viewModelScope.launch {
            taskRepository.reorderTemplates(orderedIds)
        }
    }
}
