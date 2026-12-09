package app.lifeos.core.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.lifeos.core.model.EventStreams
import app.lifeos.core.time.DayCutoff
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

private val Context.lifeOsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "life_os_prefs"
)

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun fromStoredName(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

data class UserPreferences(
    val dayCutoffHour: Int = DayCutoff.DEFAULT_CUTOFF_HOUR,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val amoledDark: Boolean = false,
    val sleepMorningHour: Int = DEFAULT_SLEEP_MORNING_HOUR,
    val sleepMorningMinute: Int = DEFAULT_SLEEP_MORNING_MINUTE,
    val sleepMiddayHour: Int = DEFAULT_SLEEP_MIDDAY_HOUR,
    val sleepMiddayMinute: Int = DEFAULT_SLEEP_MIDDAY_MINUTE,
    val lastSleepNotifiedDate: String? = null,
    val lastSleepMiddayRemindedDate: String? = null,
    val driveConnected: Boolean = false,
    val driveRootFolderId: String? = null,
    val lastDriveSyncTs: Long? = null,
    val lastDriveSyncError: String? = null,
    val driveUsedBytes: Long? = null,
    val driveLimitBytes: Long? = null,
    val screenEnabled: Boolean = true,
    val appSessionEnabled: Boolean = true,
    val webEnabled: Boolean = true,
    val sleepEnabled: Boolean = true,
    val notifCountEnabled: Boolean = true,
    val stepsEnabled: Boolean = true
) {
    val formattedCutoffHour: String
        get() = formatCutoffHour(dayCutoffHour)

    val sleepMorningMinutesOfDay: Int
        get() = clampHour(sleepMorningHour) * 60 + clampMinute(sleepMorningMinute)

    val sleepMiddayMinutesOfDay: Int
        get() = clampHour(sleepMiddayHour) * 60 + clampMinute(sleepMiddayMinute)

    val formattedSleepMorningTime: String
        get() = formatHourMinute(sleepMorningHour, sleepMorningMinute)

    val formattedSleepMiddayTime: String
        get() = formatHourMinute(sleepMiddayHour, sleepMiddayMinute)

    fun isStreamEnabled(stream: String): Boolean = when (stream) {
        EventStreams.SCREEN -> screenEnabled
        EventStreams.APP_SESSION -> appSessionEnabled
        EventStreams.WEB -> webEnabled
        EventStreams.SLEEP_API -> sleepEnabled
        EventStreams.NOTIF_COUNT -> notifCountEnabled
        EventStreams.STEPS -> stepsEnabled
        else -> true
    }

    companion object {
        const val MIN_CUTOFF_HOUR = 0
        const val MAX_CUTOFF_HOUR = 23

        const val DEFAULT_SLEEP_MORNING_HOUR = 8
        const val DEFAULT_SLEEP_MORNING_MINUTE = 0
        const val DEFAULT_SLEEP_MIDDAY_HOUR = 12
        const val DEFAULT_SLEEP_MIDDAY_MINUTE = 30

        fun clampCutoffHour(hour: Int): Int =
            hour.coerceIn(MIN_CUTOFF_HOUR, MAX_CUTOFF_HOUR)

        fun clampHour(hour: Int): Int = hour.coerceIn(0, 23)

        fun clampMinute(minute: Int): Int = minute.coerceIn(0, 59)

        fun formatCutoffHour(hour: Int): String =
            String.format(Locale.US, "%02d:00", clampCutoffHour(hour))

        fun formatHourMinute(hour: Int, minute: Int): String =
            String.format(Locale.US, "%02d:%02d", clampHour(hour), clampMinute(minute))
    }
}

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {

    val preferences: Flow<UserPreferences> = context.lifeOsDataStore.data.map { prefs ->
        val storedCutoff = prefs[KEY_DAY_CUTOFF_HOUR] ?: DayCutoff.DEFAULT_CUTOFF_HOUR
        val morningHour = prefs[KEY_SLEEP_MORNING_HOUR] ?: UserPreferences.DEFAULT_SLEEP_MORNING_HOUR
        val morningMinute = prefs[KEY_SLEEP_MORNING_MINUTE] ?: UserPreferences.DEFAULT_SLEEP_MORNING_MINUTE
        val middayHour = prefs[KEY_SLEEP_MIDDAY_HOUR] ?: UserPreferences.DEFAULT_SLEEP_MIDDAY_HOUR
        val middayMinute = prefs[KEY_SLEEP_MIDDAY_MINUTE] ?: UserPreferences.DEFAULT_SLEEP_MIDDAY_MINUTE

        UserPreferences(
            dayCutoffHour = UserPreferences.clampCutoffHour(storedCutoff),
            themeMode = ThemeMode.fromStoredName(prefs[KEY_THEME_MODE]),
            amoledDark = prefs[KEY_AMOLED_DARK] ?: false,
            sleepMorningHour = UserPreferences.clampHour(morningHour),
            sleepMorningMinute = UserPreferences.clampMinute(morningMinute),
            sleepMiddayHour = UserPreferences.clampHour(middayHour),
            sleepMiddayMinute = UserPreferences.clampMinute(middayMinute),
            lastSleepNotifiedDate = prefs[KEY_LAST_SLEEP_NOTIFIED_DATE],
            lastSleepMiddayRemindedDate = prefs[KEY_LAST_SLEEP_MIDDAY_REMINDED_DATE],
            driveConnected = prefs[KEY_DRIVE_CONNECTED] ?: false,
            driveRootFolderId = prefs[KEY_DRIVE_ROOT_FOLDER_ID],
            lastDriveSyncTs = prefs[KEY_LAST_DRIVE_SYNC_TS],
            lastDriveSyncError = prefs[KEY_LAST_DRIVE_SYNC_ERROR],
            driveUsedBytes = prefs[KEY_DRIVE_USED_BYTES],
            driveLimitBytes = prefs[KEY_DRIVE_LIMIT_BYTES],
            screenEnabled = prefs[KEY_STREAM_SCREEN_ENABLED] ?: true,
            appSessionEnabled = prefs[KEY_STREAM_APP_SESSION_ENABLED] ?: true,
            webEnabled = prefs[KEY_STREAM_WEB_ENABLED] ?: true,
            sleepEnabled = prefs[KEY_STREAM_SLEEP_ENABLED] ?: true,
            notifCountEnabled = prefs[KEY_STREAM_NOTIF_COUNT_ENABLED] ?: true,
            stepsEnabled = prefs[KEY_STREAM_STEPS_ENABLED] ?: true
        )
    }

    suspend fun setDayCutoffHour(hour: Int) {
        val clamped = UserPreferences.clampCutoffHour(hour)
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_DAY_CUTOFF_HOUR] = clamped
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.name
        }
    }

    suspend fun setAmoledDark(enabled: Boolean) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_AMOLED_DARK] = enabled
        }
    }

    suspend fun setSleepMorningTime(hour: Int, minute: Int) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_SLEEP_MORNING_HOUR] = UserPreferences.clampHour(hour)
            prefs[KEY_SLEEP_MORNING_MINUTE] = UserPreferences.clampMinute(minute)
        }
    }

    suspend fun setSleepMiddayTime(hour: Int, minute: Int) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_SLEEP_MIDDAY_HOUR] = UserPreferences.clampHour(hour)
            prefs[KEY_SLEEP_MIDDAY_MINUTE] = UserPreferences.clampMinute(minute)
        }
    }

    suspend fun setLastSleepNotifiedDate(date: String) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_LAST_SLEEP_NOTIFIED_DATE] = date
        }
    }

    suspend fun setLastSleepMiddayRemindedDate(date: String) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_LAST_SLEEP_MIDDAY_REMINDED_DATE] = date
        }
    }

    suspend fun setDriveConnected(connected: Boolean) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_DRIVE_CONNECTED] = connected
        }
    }

    suspend fun setDriveRootFolderId(folderId: String?) {
        context.lifeOsDataStore.edit { prefs ->
            if (folderId.isNullOrBlank()) {
                prefs.remove(KEY_DRIVE_ROOT_FOLDER_ID)
            } else {
                prefs[KEY_DRIVE_ROOT_FOLDER_ID] = folderId
            }
        }
    }

    suspend fun recordDriveSyncSuccess(timestampUtc: Long) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_LAST_DRIVE_SYNC_TS] = timestampUtc
            prefs.remove(KEY_LAST_DRIVE_SYNC_ERROR)
        }
    }

    suspend fun recordDriveSyncError(error: String?) {
        context.lifeOsDataStore.edit { prefs ->
            if (error.isNullOrBlank()) {
                prefs.remove(KEY_LAST_DRIVE_SYNC_ERROR)
            } else {
                prefs[KEY_LAST_DRIVE_SYNC_ERROR] = error
            }
        }
    }

    suspend fun setDriveQuota(usedBytes: Long, limitBytes: Long) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_DRIVE_USED_BYTES] = usedBytes.coerceAtLeast(0L)
            prefs[KEY_DRIVE_LIMIT_BYTES] = limitBytes.coerceAtLeast(0L)
        }
    }

    suspend fun clearDriveState() {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_DRIVE_CONNECTED] = false
            prefs.remove(KEY_DRIVE_ROOT_FOLDER_ID)
            prefs.remove(KEY_LAST_DRIVE_SYNC_TS)
            prefs.remove(KEY_LAST_DRIVE_SYNC_ERROR)
            prefs.remove(KEY_DRIVE_USED_BYTES)
            prefs.remove(KEY_DRIVE_LIMIT_BYTES)
        }
    }

    suspend fun setStreamEnabled(stream: String, enabled: Boolean) {
        val key = when (stream) {
            EventStreams.SCREEN -> KEY_STREAM_SCREEN_ENABLED
            EventStreams.APP_SESSION -> KEY_STREAM_APP_SESSION_ENABLED
            EventStreams.WEB -> KEY_STREAM_WEB_ENABLED
            EventStreams.SLEEP_API -> KEY_STREAM_SLEEP_ENABLED
            EventStreams.NOTIF_COUNT -> KEY_STREAM_NOTIF_COUNT_ENABLED
            EventStreams.STEPS -> KEY_STREAM_STEPS_ENABLED
            else -> return
        }
        context.lifeOsDataStore.edit { prefs ->
            prefs[key] = enabled
        }
    }

    suspend fun setScreenEnabled(enabled: Boolean) =
        setStreamEnabled(EventStreams.SCREEN, enabled)

    suspend fun setAppSessionEnabled(enabled: Boolean) =
        setStreamEnabled(EventStreams.APP_SESSION, enabled)

    suspend fun setWebEnabled(enabled: Boolean) =
        setStreamEnabled(EventStreams.WEB, enabled)

    suspend fun setSleepEnabled(enabled: Boolean) =
        setStreamEnabled(EventStreams.SLEEP_API, enabled)

    suspend fun setNotifCountEnabled(enabled: Boolean) =
        setStreamEnabled(EventStreams.NOTIF_COUNT, enabled)

    suspend fun setStepsEnabled(enabled: Boolean) =
        setStreamEnabled(EventStreams.STEPS, enabled)

    private companion object {
        val KEY_DAY_CUTOFF_HOUR = intPreferencesKey("day_cutoff_hour")
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_AMOLED_DARK = booleanPreferencesKey("amoled_dark")
        val KEY_SLEEP_MORNING_HOUR = intPreferencesKey("sleep_morning_hour")
        val KEY_SLEEP_MORNING_MINUTE = intPreferencesKey("sleep_morning_minute")
        val KEY_SLEEP_MIDDAY_HOUR = intPreferencesKey("sleep_midday_hour")
        val KEY_SLEEP_MIDDAY_MINUTE = intPreferencesKey("sleep_midday_minute")
        val KEY_LAST_SLEEP_NOTIFIED_DATE = stringPreferencesKey("last_sleep_notified_date")
        val KEY_LAST_SLEEP_MIDDAY_REMINDED_DATE = stringPreferencesKey("last_sleep_midday_reminded_date")
        val KEY_DRIVE_CONNECTED = booleanPreferencesKey("drive_connected")
        val KEY_DRIVE_ROOT_FOLDER_ID = stringPreferencesKey("drive_root_folder_id")
        val KEY_LAST_DRIVE_SYNC_TS = longPreferencesKey("last_drive_sync_ts")
        val KEY_LAST_DRIVE_SYNC_ERROR = stringPreferencesKey("last_drive_sync_error")
        val KEY_DRIVE_USED_BYTES = longPreferencesKey("drive_used_bytes")
        val KEY_DRIVE_LIMIT_BYTES = longPreferencesKey("drive_limit_bytes")
        val KEY_STREAM_SCREEN_ENABLED = booleanPreferencesKey("stream_screen_enabled")
        val KEY_STREAM_APP_SESSION_ENABLED = booleanPreferencesKey("stream_app_session_enabled")
        val KEY_STREAM_WEB_ENABLED = booleanPreferencesKey("stream_web_enabled")
        val KEY_STREAM_SLEEP_ENABLED = booleanPreferencesKey("stream_sleep_enabled")
        val KEY_STREAM_NOTIF_COUNT_ENABLED = booleanPreferencesKey("stream_notif_count_enabled")
        val KEY_STREAM_STEPS_ENABLED = booleanPreferencesKey("stream_steps_enabled")
    }
}
