package app.lifeos.ui.sleep

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.rollups.DailyRollupRepository
import app.lifeos.core.sleep.SleepRepository
import app.lifeos.core.time.DayCutoff
import app.lifeos.ui.screen.WeeklyBarDayItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SleepViewModel @Inject constructor(
    private val sleepRepository: SleepRepository,
    private val dailyRollupRepository: DailyRollupRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val selectedDateOverrideFlow = MutableStateFlow<String?>(null)
    private val editingNightFlow = MutableStateFlow<SleepNightDisplayItem?>(null)
    private val editingDateOverrideFlow = MutableStateFlow<String?>(null)
    private val isRecomputingFlow = MutableStateFlow(false)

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

    val uiState: StateFlow<SleepUiState> = dateWindowFlow
        .flatMapLatest { (startDate, todayDate) ->
            combine(
                sleepRepository.observeNightsInRange(startDate, todayDate),
                dailyRollupRepository.observeRollupsInRange(startDate, todayDate),
                combine(
                    selectedDateOverrideFlow,
                    editingNightFlow,
                    editingDateOverrideFlow,
                    isRecomputingFlow
                ) { selDate, editNight, editDate, recomputing ->
                    QuadState(selDate, editNight, editDate, recomputing)
                }
            ) { nights, rollups, meta ->
                val windowDates = buildWindowDates(startDate, 7)
                val effectiveSelected = meta.selectedDateOverride
                    ?.takeIf { it in windowDates }
                    ?: todayDate

                val rollupByDate = rollups.associateBy { it.localDate }
                val primaryByDate = nights
                    .filter { !it.nap }
                    .associateBy { it.nightDate }

                val weeklyBars = windowDates.map { dateStr ->
                    val localDate = LocalDate.parse(dateStr)
                    val shortDay = localDate.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
                    val durationMs = primaryByDate[dateStr]?.let {
                        (it.wakeTs - it.bedTs).coerceAtLeast(0L)
                    } ?: (rollupByDate[dateStr]?.sleepDurationMs ?: 0L)

                    WeeklyBarDayItem(
                        localDate = dateStr,
                        shortLabel = shortDay,
                        durationMs = durationMs
                    )
                }

                val selectedNights = nights.filter { it.nightDate == effectiveSelected }
                val primaryItem = selectedNights
                    .firstOrNull { !it.nap }
                    ?.let { toDisplayItem(it) }
                val napItems = selectedNights
                    .filter { it.nap }
                    .sortedBy { it.bedTs }
                    .map { toDisplayItem(it) }

                val recentPrimaries = nights
                    .filter { !it.nap }
                    .sortedByDescending { it.nightDate }
                    .map { toDisplayItem(it) }

                SleepUiState(
                    todayDate = todayDate,
                    selectedDate = effectiveSelected,
                    primaryNight = primaryItem,
                    naps = napItems,
                    recentNights = recentPrimaries,
                    weeklyBars = weeklyBars,
                    editingNight = meta.editingNight,
                    editingDateOverride = meta.editingDateOverride,
                    isRecomputing = meta.isRecomputing
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SleepUiState()
        )

    fun selectDate(localDate: String) {
        selectedDateOverrideFlow.value = localDate
    }

    fun refreshTodaySleep() {
        val today = uiState.value.todayDate
        if (today.isEmpty() || isRecomputingFlow.value) return
        viewModelScope.launch {
            isRecomputingFlow.value = true
            try {
                sleepRepository.computeAndSaveNight(
                    nightDate = today,
                    onlyIfUnverifiedAuto = true
                )
            } finally {
                isRecomputingFlow.value = false
            }
        }
    }

    fun confirmNight(nightId: Long) {
        viewModelScope.launch {
            sleepRepository.confirmNight(nightId)
        }
    }

    fun openEditor(night: SleepNightDisplayItem) {
        editingDateOverrideFlow.value = night.nightDate
        editingNightFlow.value = night
    }

    fun openEditorForDate(nightDate: String) {
        if (nightDate.isBlank()) return
        selectedDateOverrideFlow.value = nightDate
        viewModelScope.launch {
            val existing = sleepRepository.getPrimaryNightForDate(nightDate)
            editingDateOverrideFlow.value = nightDate
            editingNightFlow.value = existing?.let { toDisplayItem(it) }
        }
    }

    fun dismissEditor() {
        editingNightFlow.value = null
        editingDateOverrideFlow.value = null
    }

    fun saveEdit(
        nightDate: String,
        bedTs: Long,
        wakeTs: Long
    ) {
        if (wakeTs <= bedTs || nightDate.isBlank()) return
        val currentEditing = editingNightFlow.value
        viewModelScope.launch {
            if (currentEditing != null && currentEditing.id > 0L) {
                sleepRepository.editNight(
                    nightId = currentEditing.id,
                    bedTs = bedTs,
                    wakeTs = wakeTs
                )
            } else {
                sleepRepository.upsertManualNight(
                    nightDate = nightDate,
                    bedTs = bedTs,
                    wakeTs = wakeTs
                )
            }
            dismissEditor()
        }
    }

    private fun toDisplayItem(entity: SleepNightEntity): SleepNightDisplayItem {
        val zone = ZoneId.systemDefault()
        val bedLabel = Instant.ofEpochMilli(entity.bedTs)
            .atZone(zone)
            .format(TIME_FORMATTER)
        val wakeLabel = Instant.ofEpochMilli(entity.wakeTs)
            .atZone(zone)
            .format(TIME_FORMATTER)
        val durationMs = (entity.wakeTs - entity.bedTs).coerceAtLeast(0L)
        val pct = (entity.confidence * 100f).roundToInt().coerceIn(0, 100)

        return SleepNightDisplayItem(
            id = entity.id,
            nightDate = entity.nightDate,
            bedTs = entity.bedTs,
            wakeTs = entity.wakeTs,
            bedLabel = bedLabel,
            wakeLabel = wakeLabel,
            durationMs = durationMs,
            durationLabel = formatSleepDuration(durationMs),
            awakenings = entity.awakenings,
            confidence = entity.confidence,
            confidenceLabel = "$pct% conf",
            verified = entity.verified,
            source = entity.source,
            nap = entity.nap
        )
    }

    private fun buildWindowDates(startDate: String, count: Int): List<String> {
        val start = LocalDate.parse(startDate)
        return List(count) { offset ->
            start.plusDays(offset.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
        }
    }

    private data class QuadState(
        val selectedDateOverride: String?,
        val editingNight: SleepNightDisplayItem?,
        val editingDateOverride: String?,
        val isRecomputing: Boolean
    )

    private companion object {
        val TIME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    }
}

internal fun formatSleepDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "0m"
    val totalMinutes = durationMs / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours > 0L -> "${hours}h ${minutes}m"
        totalMinutes > 0L -> "${totalMinutes}m"
        else -> "<1m"
    }
}
