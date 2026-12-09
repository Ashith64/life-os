package app.lifeos.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.BuildConfig
import app.lifeos.core.db.LifeOsDatabase
import app.lifeos.core.db.dao.DatabaseTableCounts
import app.lifeos.core.db.dao.DiagnosticsDao
import app.lifeos.core.prefs.UserPreferences
import app.lifeos.core.prefs.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class DiagnosticsUiState(
    val appVersion: String = BuildConfig.VERSION_NAME,
    val schemaVersion: Int = LifeOsDatabase.SCHEMA_VERSION,
    val formattedCutoffHour: String = UserPreferences().formattedCutoffHour,
    val tableCounts: DatabaseTableCounts = DatabaseTableCounts(),
    val lastHeartbeatStatus: String = "Not scheduled yet (Phase 3)",
    val lastRollupStatus: String = "Not computed yet (Phase 3)",
    val lastDriveSyncStatus: String = "Not configured yet (Phase 5)"
)

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    diagnosticsDao: DiagnosticsDao,
    preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    val uiState: StateFlow<DiagnosticsUiState> = combine(
        diagnosticsDao.observeTableCounts(),
        preferencesRepository.preferences
    ) { counts, prefs ->
        DiagnosticsUiState(
            appVersion = BuildConfig.VERSION_NAME,
            schemaVersion = LifeOsDatabase.SCHEMA_VERSION,
            formattedCutoffHour = prefs.formattedCutoffHour,
            tableCounts = counts
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DiagnosticsUiState()
    )
}
