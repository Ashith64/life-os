package app.lifeos.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.collectors.usage.BatterySnapshotPayload
import app.lifeos.collectors.usage.CollectorStateSnapshot
import app.lifeos.collectors.usage.CollectorStateStore
import app.lifeos.collectors.usage.HeartbeatPayload
import app.lifeos.collectors.usage.UsageCollectorCoordinator
import app.lifeos.collectors.usage.UsageCollectorWorker
import app.lifeos.core.db.dao.EventDao
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.model.toEnvelope
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.time.DayCutoff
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

data class DebugEventSummary(
    val id: String,
    val timestampLabel: String,
    val detail: String
)

data class UsageDebugUiState(
    val todayDate: String = "",
    val collectorState: CollectorStateSnapshot = CollectorStateSnapshot(),
    val screenEventCountToday: Int = 0,
    val appSessionCountToday: Int = 0,
    val batteryCountToday: Int = 0,
    val heartbeatCountToday: Int = 0,
    val recentHeartbeats: List<DebugEventSummary> = emptyList(),
    val recentBatterySnapshots: List<DebugEventSummary> = emptyList(),
    val isRunningCatchUp: Boolean = false,
    val lastManualStatus: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class UsageDebugViewModel @Inject constructor(
    private val collectorStateStore: CollectorStateStore,
    private val eventDao: EventDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val usageCollectorCoordinator: UsageCollectorCoordinator
) : ViewModel() {

    private val json: Json = EventEnvelope.DefaultJson
    private val isRunningFlow = MutableStateFlow(false)
    private val manualStatusFlow = MutableStateFlow<String?>(null)

    private val todayDateFlow = preferencesRepository.preferences
        .map { prefs ->
            val nowMs = System.currentTimeMillis()
            val tzOffsetMin = ZoneId.systemDefault().rules
                .getOffset(Instant.ofEpochMilli(nowMs))
                .totalSeconds / 60
            DayCutoff.deriveLocalDate(nowMs, tzOffsetMin, prefs.dayCutoffHour)
        }
        .distinctUntilChanged()

    val uiState: StateFlow<UsageDebugUiState> = todayDateFlow
        .flatMapLatest { today ->
            val streamCountsAndEvents = combine(
                eventDao.observeByDateAndStream(today, EventStreams.SCREEN),
                eventDao.observeByDateAndStream(today, EventStreams.APP_SESSION),
                eventDao.observeByDateAndStream(today, EventStreams.BATTERY),
                eventDao.observeByDateAndStream(today, EventStreams.HEARTBEAT)
            ) { screenList, sessionList, batteryList, heartbeatList ->
                val recentHeartbeats = heartbeatList
                    .takeLast(5)
                    .asReversed()
                    .map { entity ->
                        val env = entity.toEnvelope(json)
                        val payload = runCatching {
                            json.decodeFromJsonElement<HeartbeatPayload>(env.payload)
                        }.getOrNull()
                        val detail = if (payload != null) {
                            "${payload.source} • screen:${payload.usageEventCount} sess:${payload.sessionCount} access:${payload.usageAccessGranted}"
                        } else {
                            entity.source
                        }
                        DebugEventSummary(
                            id = entity.id,
                            timestampLabel = formatTs(entity.tsUtc),
                            detail = detail
                        )
                    }

                val recentBattery = batteryList
                    .takeLast(5)
                    .asReversed()
                    .map { entity ->
                        val env = entity.toEnvelope(json)
                        val payload = runCatching {
                            json.decodeFromJsonElement<BatterySnapshotPayload>(env.payload)
                        }.getOrNull()
                        val detail = if (payload != null) {
                            "${payload.pct}% • charging:${payload.isCharging} (${payload.pluggedType})"
                        } else {
                            entity.type
                        }
                        DebugEventSummary(
                            id = entity.id,
                            timestampLabel = formatTs(entity.tsUtc),
                            detail = detail
                        )
                    }

                StreamStatsSnapshot(
                    screenCount = screenList.size,
                    sessionCount = sessionList.size,
                    batteryCount = batteryList.size,
                    heartbeatCount = heartbeatList.size,
                    recentHeartbeats = recentHeartbeats,
                    recentBattery = recentBattery
                )
            }

            combine(
                collectorStateStore.state,
                streamCountsAndEvents,
                isRunningFlow,
                manualStatusFlow
            ) { collectorState, stats, isRunning, manualStatus ->
                UsageDebugUiState(
                    todayDate = today,
                    collectorState = collectorState,
                    screenEventCountToday = stats.screenCount,
                    appSessionCountToday = stats.sessionCount,
                    batteryCountToday = stats.batteryCount,
                    heartbeatCountToday = stats.heartbeatCount,
                    recentHeartbeats = stats.recentHeartbeats,
                    recentBatterySnapshots = stats.recentBattery,
                    isRunningCatchUp = isRunning,
                    lastManualStatus = manualStatus
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = UsageDebugUiState()
        )

    fun runCatchUpAndRebuildNow() {
        if (isRunningFlow.value) return
        viewModelScope.launch {
            isRunningFlow.value = true
            manualStatusFlow.value = null
            val result = usageCollectorCoordinator.collectNow(
                source = UsageCollectorWorker.SOURCE_MANUAL_DEBUG
            )
            manualStatusFlow.value = if (result.succeeded) {
                "Stored ${result.usageEventsStored} screen, ${result.sessionsStored} sessions (${result.affectedDates.size} day(s) rebuilt)"
            } else {
                "Failed: ${result.errorSummary ?: "Unknown error"}"
            }
            isRunningFlow.value = false
        }
    }

    private fun formatTs(tsUtc: Long): String {
        if (tsUtc <= 0L) return "—"
        return Instant.ofEpochMilli(tsUtc)
            .atZone(ZoneId.systemDefault())
            .format(TS_FORMATTER)
    }

    private data class StreamStatsSnapshot(
        val screenCount: Int,
        val sessionCount: Int,
        val batteryCount: Int,
        val heartbeatCount: Int,
        val recentHeartbeats: List<DebugEventSummary>,
        val recentBattery: List<DebugEventSummary>
    )

    private companion object {
        val TS_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)
    }
}
