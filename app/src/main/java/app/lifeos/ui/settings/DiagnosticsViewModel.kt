package app.lifeos.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.BuildConfig
import app.lifeos.collectors.usage.CollectorStateStore
import app.lifeos.core.db.LifeOsDatabase
import app.lifeos.core.db.dao.DatabaseTableCounts
import app.lifeos.core.db.dao.DiagnosticsDao
import app.lifeos.core.db.dao.EventDao
import app.lifeos.core.model.EventStreams
import app.lifeos.core.prefs.UserPreferences
import app.lifeos.core.prefs.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

data class DiagnosticsUiState(
    val appVersion: String = BuildConfig.VERSION_NAME,
    val schemaVersion: Int = LifeOsDatabase.SCHEMA_VERSION,
    val formattedCutoffHour: String = UserPreferences().formattedCutoffHour,
    val tableCounts: DatabaseTableCounts = DatabaseTableCounts(),
    val lastHeartbeatStatus: String = "Waiting for first run",
    val lastRollupStatus: String = "Not computed yet (Slice 4)",
    val lastDriveSyncStatus: String = "Not configured yet (Phase 5)"
)

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    diagnosticsDao: DiagnosticsDao,
    preferencesRepository: UserPreferencesRepository,
    collectorStateStore: CollectorStateStore,
    private val eventDao: EventDao
) : ViewModel() {

    val uiState: StateFlow<DiagnosticsUiState> = combine(
        diagnosticsDao.observeTableCounts(),
        preferencesRepository.preferences,
        collectorStateStore.state
    ) { counts, prefs, collectorState ->
        val latestHeartbeatTs = if (collectorState.lastHeartbeatTs > 0L) {
            collectorState.lastHeartbeatTs
        } else {
            eventDao.getLatestTimestampForStream(EventStreams.HEARTBEAT) ?: 0L
        }

        val heartbeatText = when {
            latestHeartbeatTs > 0L -> formatTimestamp(latestHeartbeatTs)
            !collectorState.lastCollectorError.isNullOrBlank() -> "Error: ${collectorState.lastCollectorError}"
            else -> "Waiting for first run"
        }

        DiagnosticsUiState(
            appVersion = BuildConfig.VERSION_NAME,
            schemaVersion = LifeOsDatabase.SCHEMA_VERSION,
            formattedCutoffHour = prefs.formattedCutoffHour,
            tableCounts = counts,
            lastHeartbeatStatus = heartbeatText
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DiagnosticsUiState()
    )

    private fun formatTimestamp(tsUtc: Long): String {
        return Instant.ofEpochMilli(tsUtc)
            .atZone(ZoneId.systemDefault())
            .format(TIMESTAMP_FORMATTER)
    }

    private companion object {
        val TIMESTAMP_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
    }
}
