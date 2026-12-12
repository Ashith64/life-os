package app.lifeos.ui.journal

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.core.db.entity.AttachmentEntity
import app.lifeos.core.db.entity.JournalQuestionEntity
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.journal.JournalAnswerCodec
import app.lifeos.core.journal.JournalAnswerSnapshot
import app.lifeos.core.journal.JournalRepository
import app.lifeos.core.media.AttachmentPreviewManager
import app.lifeos.core.media.MediaCompressionWorker
import app.lifeos.core.prefs.UserPreferences
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.time.DayCutoff
import app.lifeos.features.journal.JournalReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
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
    val attachments: List<AttachmentEntity> = emptyList(),
    val previewFiles: Map<Long, File> = emptyMap(),
    val loggedDates: Set<String> = emptySet(),
    val streakDays: Int = 0,
    val isSaving: Boolean = false,
    val lastSavedTimeLabel: String? = null,
    val statusMessage: String? = null,
    val reminderEnabled: Boolean = false,
    val reminderHour: Int = 21,
    val reminderMinute: Int = 0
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
    val lastSavedTimeLabel: String? = null,
    val statusMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class JournalViewModel @Inject constructor(
    private val journalRepository: JournalRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val dayMirrorRegenerator: DayMirrorRegenerator,
    private val attachmentPreviewManager: AttachmentPreviewManager,
    private val journalReminderScheduler: JournalReminderScheduler
) : ViewModel() {

    private val todayDateFlow = MutableStateFlow("")
    private val selectedDateFlow = MutableStateFlow("")
    private val draftFlow = MutableStateFlow(JournalDraftState())
    private val previewFilesFlow = MutableStateFlow<Map<Long, File>>(emptyMap())
    private var autoSaveJob: Job? = null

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
            val entryFlow = journalRepository.observeEntryForDate(selectedDate)
            val attachmentsFlow = entryFlow
                .flatMapLatest { entry ->
                    if (entry == null) {
                        flowOf(emptyList())
                    } else {
                        journalRepository.observeAttachmentsForEntry(entry.id)
                    }
                }
                .onEach { attachments ->
                    materializePreviews(attachments)
                }

            val loggedDatesFlow = journalRepository.observeLoggedDates()
            val metaFlow = combine(
                todayDateFlow,
                draftFlow,
                previewFilesFlow,
                loggedDatesFlow,
                preferencesRepository.preferences
            ) { today, draft, previews, datesList, prefs ->
                JournalMetaBundle(today, draft, previews, datesList, prefs)
            }

            combine(
                journalRepository.observeActiveQuestions(),
                entryFlow,
                attachmentsFlow,
                metaFlow
            ) { activeQuestions, savedEntry, attachments, meta ->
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

                val dateSet = meta.loggedDates.toSet()
                val streak = computeJournalStreak(meta.todayDate, dateSet)

                JournalUiState(
                    selectedDate = selectedDate,
                    todayDate = meta.todayDate,
                    activeQuestions = activeQuestions,
                    draftAnswers = meta.draft.answers,
                    historicalAnswers = historicalAnswers,
                    freeText = meta.draft.freeText,
                    mood = meta.draft.mood,
                    attachments = attachments,
                    previewFiles = meta.previewFiles,
                    loggedDates = dateSet,
                    streakDays = streak,
                    isSaving = meta.draft.isSaving,
                    lastSavedTimeLabel = meta.draft.lastSavedTimeLabel,
                    statusMessage = meta.draft.statusMessage,
                    reminderEnabled = meta.prefs.journalReminderEnabled,
                    reminderHour = meta.prefs.journalReminderHour,
                    reminderMinute = meta.prefs.journalReminderMinute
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
        scheduleAutoSave()
    }

    fun onFreeTextChanged(value: String) {
        draftFlow.update { current ->
            current.copy(
                freeText = value,
                statusMessage = null
            )
        }
        scheduleAutoSave()
    }

    fun onSelectMood(value: Int) {
        draftFlow.update { current ->
            current.copy(
                mood = if (current.mood == value) null else value,
                statusMessage = null
            )
        }
        scheduleAutoSave(delayMs = 200L)
    }

    private fun scheduleAutoSave(delayMs: Long = 650L) {
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(delayMs)
            saveEntryInternal(silent = true)
        }
    }

    fun saveEntry() {
        autoSaveJob?.cancel()
        viewModelScope.launch {
            saveEntryInternal(silent = false)
        }
    }

    private suspend fun saveEntryInternal(silent: Boolean) {
        val date = selectedDateFlow.value
        val draft = draftFlow.value
        if (date.isEmpty() || draft.loadedDate != date) return

        val hasAnyContent = draft.freeText.isNotBlank() ||
            draft.mood != null ||
            draft.answers.values.any { it.isNotBlank() }
        if (silent && !hasAnyContent && journalRepository.getEntryForDate(date) == null) {
            return
        }

        val state = uiState.value
        draftFlow.update { it.copy(isSaving = true) }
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
                lastSavedTimeLabel = null,
                statusMessage = null
            )
        }
    }

    fun onMediaPicked(uri: Uri, mimeType: String?) {
        val date = selectedDateFlow.value
        if (date.isEmpty()) return

        val kind = when {
            mimeType?.startsWith("video/") == true -> MediaCompressionWorker.KIND_VIDEO
            else -> MediaCompressionWorker.KIND_PHOTO
        }

        viewModelScope.launch {
            val entryId = journalRepository.ensureEntryForDate(date)
            attachmentPreviewManager.enqueueCompression(
                localDate = date,
                entryId = entryId,
                sourceUri = uri,
                kind = kind,
                displayName = null,
                mimeType = mimeType
            )
            draftFlow.update {
                it.copy(statusMessage = "Compressing media in background...")
            }
        }
    }

    fun onFilePicked(uri: Uri, displayName: String?, mimeType: String?) {
        val date = selectedDateFlow.value
        if (date.isEmpty()) return

        viewModelScope.launch {
            val entryId = journalRepository.ensureEntryForDate(date)
            attachmentPreviewManager.enqueueCompression(
                localDate = date,
                entryId = entryId,
                sourceUri = uri,
                kind = MediaCompressionWorker.KIND_FILE,
                displayName = displayName,
                mimeType = mimeType
            )
            draftFlow.update {
                it.copy(statusMessage = "Saving attachment in background...")
            }
        }
    }

    fun openAttachment(
        attachment: AttachmentEntity,
        onReady: (Uri, String) -> Unit
    ) {
        viewModelScope.launch {
            val uri = attachmentPreviewManager.getShareUri(attachment) ?: return@launch
            onReady(uri, attachment.mime)
        }
    }

    fun deleteAttachment(attachment: AttachmentEntity) {
        val date = selectedDateFlow.value
        if (date.isEmpty()) return

        viewModelScope.launch {
            journalRepository.deleteAttachment(attachment, localDate = date)
            previewFilesFlow.update { it - attachment.id }
            draftFlow.update { it.copy(statusMessage = "Attachment deleted.") }
        }
    }

    private fun materializePreviews(attachments: List<AttachmentEntity>) {
        if (attachments.isEmpty()) return
        viewModelScope.launch {
            val updated = previewFilesFlow.value.toMutableMap()
            var changed = false
            for (attachment in attachments) {
                val isPreviewable = attachment.mime.startsWith("image/") ||
                    attachment.mime.startsWith("video/") ||
                    attachment.mime.startsWith("audio/")
                if (isPreviewable && attachment.id !in updated) {
                    attachmentPreviewManager.getDecryptedPreviewFile(attachment)?.let { file ->
                        updated[attachment.id] = file
                        changed = true
                    }
                }
            }
            if (changed) {
                previewFilesFlow.value = updated
            }
        }
    }

    suspend fun resolvePreviewFile(attachment: AttachmentEntity): File? {
        previewFilesFlow.value[attachment.id]?.takeIf { it.exists() }?.let { return it }
        val decrypted = attachmentPreviewManager.getDecryptedPreviewFile(attachment) ?: return null
        previewFilesFlow.update { current -> current + (attachment.id to decrypted) }
        return decrypted
    }

    fun selectDate(localDate: String) {
        val today = todayDateFlow.value
        if (localDate.isEmpty() || (today.isNotEmpty() && localDate > today)) return
        val previousPending = autoSaveJob?.isActive == true
        autoSaveJob?.cancel()
        viewModelScope.launch {
            if (previousPending) {
                saveEntryInternal(silent = true)
            }
            selectedDateFlow.value = localDate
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
                lastSavedTimeLabel = null,
                statusMessage = null
            )
        }
    }

    private fun computeJournalStreak(todayDate: String, loggedDates: Set<String>): Int {
        if (todayDate.isEmpty() || loggedDates.isEmpty()) return 0
        var cursor = runCatching { LocalDate.parse(todayDate) }.getOrNull() ?: return 0
        if (todayDate !in loggedDates) {
            cursor = cursor.minusDays(1L)
        }
        var streak = 0
        while (cursor.format(DateTimeFormatter.ISO_LOCAL_DATE) in loggedDates) {
            streak += 1
            cursor = cursor.minusDays(1L)
        }
        return streak
    }

    fun setJournalReminder(enabled: Boolean, hour: Int, minute: Int) {
        viewModelScope.launch {
            val cleanHour = hour.coerceIn(0, 23)
            val cleanMinute = minute.coerceIn(0, 59)
            preferencesRepository.setJournalReminder(
                enabled = enabled,
                hour = cleanHour,
                minute = cleanMinute
            )
            journalReminderScheduler.scheduleDaily(
                enabled = enabled,
                hour = cleanHour,
                minute = cleanMinute
            )
        }
    }

    private data class JournalMetaBundle(
        val todayDate: String,
        val draft: JournalDraftState,
        val previewFiles: Map<Long, File>,
        val loggedDates: List<String>,
        val prefs: UserPreferences
    )

    private fun computeLogicalToday(cutoffHour: Int): String {
        val nowMs = System.currentTimeMillis()
        val tzOffsetMin = ZoneId.systemDefault().rules.getOffset(
            Instant.ofEpochMilli(nowMs)
        ).totalSeconds / 60
        return DayCutoff.deriveLocalDate(nowMs, tzOffsetMin, cutoffHour)
    }
}
