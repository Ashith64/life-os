package app.lifeos.collectors.usage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.lifeos.core.model.EventEnvelope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.collectorStateDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "life_os_collector_state"
)

data class CollectorStateSnapshot(
    val watermarkTsUtc: Long = 0L,
    val openSessionState: OpenSessionState = OpenSessionState(),
    val lastHeartbeatTs: Long = 0L,
    val lastCollectorRunTs: Long = 0L,
    val lastCollectorSource: String? = null,
    val lastCollectorError: String? = null,
    val lastStepCounterValue: Long? = null
)

@Singleton
class CollectorStateStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json: Json = EventEnvelope.DefaultJson

    val state: Flow<CollectorStateSnapshot> = context.collectorStateDataStore.data.map { prefs ->
        val rawOpenSession = prefs[KEY_OPEN_SESSION_JSON]
        val openSession = if (rawOpenSession.isNullOrBlank()) {
            OpenSessionState()
        } else {
            runCatching {
                json.decodeFromString<OpenSessionState>(rawOpenSession)
            }.getOrDefault(OpenSessionState())
        }

        CollectorStateSnapshot(
            watermarkTsUtc = prefs[KEY_WATERMARK_TS_UTC] ?: 0L,
            openSessionState = openSession,
            lastHeartbeatTs = prefs[KEY_LAST_HEARTBEAT_TS] ?: 0L,
            lastCollectorRunTs = prefs[KEY_LAST_COLLECTOR_RUN_TS] ?: 0L,
            lastCollectorSource = prefs[KEY_LAST_COLLECTOR_SOURCE],
            lastCollectorError = prefs[KEY_LAST_COLLECTOR_ERROR],
            lastStepCounterValue = prefs[KEY_LAST_STEP_COUNTER]
        )
    }

    suspend fun readSnapshot(): CollectorStateSnapshot = state.first()

    suspend fun recordSuccess(
        watermarkTsUtc: Long,
        openSessionState: OpenSessionState,
        heartbeatTs: Long,
        runTs: Long,
        source: String,
        lastStepCounterValue: Long? = null
    ) {
        val encodedOpenSession = json.encodeToString(openSessionState)
        context.collectorStateDataStore.edit { prefs ->
            prefs[KEY_WATERMARK_TS_UTC] = watermarkTsUtc
            prefs[KEY_OPEN_SESSION_JSON] = encodedOpenSession
            prefs[KEY_LAST_HEARTBEAT_TS] = heartbeatTs
            prefs[KEY_LAST_COLLECTOR_RUN_TS] = runTs
            prefs[KEY_LAST_COLLECTOR_SOURCE] = source
            if (lastStepCounterValue != null) {
                prefs[KEY_LAST_STEP_COUNTER] = lastStepCounterValue
            }
            prefs.remove(KEY_LAST_COLLECTOR_ERROR)
        }
    }

    suspend fun recordError(
        runTs: Long,
        source: String,
        error: String
    ) {
        context.collectorStateDataStore.edit { prefs ->
            prefs[KEY_LAST_COLLECTOR_RUN_TS] = runTs
            prefs[KEY_LAST_COLLECTOR_SOURCE] = source
            prefs[KEY_LAST_COLLECTOR_ERROR] = error.take(200)
        }
    }

    private companion object {
        val KEY_WATERMARK_TS_UTC = longPreferencesKey("watermark_ts_utc")
        val KEY_OPEN_SESSION_JSON = stringPreferencesKey("open_session_json")
        val KEY_LAST_HEARTBEAT_TS = longPreferencesKey("last_heartbeat_ts")
        val KEY_LAST_COLLECTOR_RUN_TS = longPreferencesKey("last_collector_run_ts")
        val KEY_LAST_COLLECTOR_SOURCE = stringPreferencesKey("last_collector_source")
        val KEY_LAST_COLLECTOR_ERROR = stringPreferencesKey("last_collector_error")
        val KEY_LAST_STEP_COUNTER = longPreferencesKey("last_step_counter")
    }
}
