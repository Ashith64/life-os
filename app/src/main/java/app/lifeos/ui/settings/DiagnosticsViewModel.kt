package app.lifeos.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.BuildConfig
import app.lifeos.collectors.usage.CollectorStateStore
import app.lifeos.core.db.LifeOsDatabase
import app.lifeos.core.db.dao.DailyRollupDao
import app.lifeos.core.db.dao.DatabaseTableCounts
import app.lifeos.core.db.dao.DiagnosticsDao
import app.lifeos.core.db.dao.EventDao
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.prefs.UserPreferences
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.rollups.DailyRollupMetrics
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json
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
    val lastRollupStatus: String = "Not computed yet",
    val lastDriveSyncStatus: String = "Not connected"
)

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    diagnosticsDao: DiagnosticsDao,
    preferencesRepository: UserPreferencesRepository,
    collectorStateStore: CollectorStateStore,
    dailyRollupDao: DailyRollupDao,
    private val eventDao: EventDao
) : ViewModel() {

    private val json: Json = EventEnvelope.DefaultJson

    val uiState: StateFlow<DiagnosticsUiState> = combine(
        diagnosticsDao.observeTableCounts(),
        preferencesRepository.preferences,
        collectorStateStore.state,
        dailyRollupDao.observeLatestRollup()
    ) { counts, prefs, collectorState, latestRollup ->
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

        val rollupText = if (latestRollup == null) {
            "Not computed yet"
        } else {
            val decoded = runCatching {
                json.decodeFromString<DailyRollupMetrics>(latestRollup.metrics)
            }.getOrNull()
            if (decoded != null && decoded.computedAtUtc > 0L) {
                "${latestRollup.localDate} (${formatTimeOnly(decoded.computedAtUtc)})"
            } else {
                latestRollup.localDate
            }
        }

        val lastSyncTs = prefs.lastDriveSyncTs
        val driveSyncText = when {
            !prefs.lastDriveSyncError.isNullOrBlank() -> "Error: ${prefs.lastDriveSyncError}"
            prefs.driveConnected && lastSyncTs != null && lastSyncTs > 0L ->
                "Connected (${formatTimestamp(lastSyncTs)})"
            prefs.driveConnected -> "Connected (not synced yet)"
            else -> "Not connected"
        }

        DiagnosticsUiState(
            appVersion = BuildConfig.VERSION_NAME,
            schemaVersion = LifeOsDatabase.SCHEMA_VERSION,
            formattedCutoffHour = prefs.formattedCutoffHour,
            tableCounts = counts,
            lastHeartbeatStatus = heartbeatText,
            lastRollupStatus = rollupText,
            lastDriveSyncStatus = driveSyncText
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

    private fun formatTimeOnly(tsUtc: Long): String {
        return Instant.ofEpochMilli(tsUtc)
            .atZone(ZoneId.systemDefault())
            .format(TIME_ONLY_FORMATTER)
    }

    private companion object {
        val TIMESTAMP_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
        val TIME_ONLY_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    }
}
