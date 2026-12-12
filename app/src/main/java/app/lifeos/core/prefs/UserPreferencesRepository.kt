package app.lifeos.core.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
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
    val amoledDark: Boolean = true,
    val userName: String = "",
    val motivationTags: Set<String> = emptySet(),
    val onboardingCompleted: Boolean = false,
    val appLockEnabled: Boolean = false,
    val taskReminderEnabled: Boolean = false,
    val taskReminderHour: Int = 8,
    val taskReminderMinute: Int = 0,
    val journalReminderEnabled: Boolean = false,
    val journalReminderHour: Int = 21,
    val journalReminderMinute: Int = 0,
    val driveConnected: Boolean = false,
    val driveRootFolderId: String? = null,
    val lastDriveSyncTs: Long? = null,
    val lastDriveSyncError: String? = null,
    val driveUsedBytes: Long? = null,
    val driveLimitBytes: Long? = null,
    val screenEnabled: Boolean = true,
    val appSessionEnabled: Boolean = true,
    val sleepEnabled: Boolean = true,
    val stepsEnabled: Boolean = true,
    val sleepWakeupReminderEnabled: Boolean = true,
    val lastSleepWakeupPromptDate: String? = null
) {
    val formattedCutoffHour: String
        get() = formatCutoffHour(dayCutoffHour)

    fun isStreamEnabled(stream: String): Boolean = when (stream) {
        EventStreams.SCREEN -> screenEnabled
        EventStreams.APP_SESSION -> appSessionEnabled
        EventStreams.SLEEP_API -> sleepEnabled
        EventStreams.STEPS -> stepsEnabled
        else -> true
    }

    companion object {
        const val MIN_CUTOFF_HOUR = 0
        const val MAX_CUTOFF_HOUR = 23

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
        UserPreferences(
            dayCutoffHour = DayCutoff.DEFAULT_CUTOFF_HOUR,
            themeMode = ThemeMode.fromStoredName(prefs[KEY_THEME_MODE]),
            amoledDark = prefs[KEY_AMOLED_DARK] ?: true,
            userName = prefs[KEY_USER_NAME].orEmpty(),
            motivationTags = prefs[KEY_MOTIVATION_TAGS] ?: emptySet(),
            onboardingCompleted = prefs[KEY_ONBOARDING_COMPLETED] ?: false,
            appLockEnabled = prefs[KEY_APP_LOCK_ENABLED] ?: false,
            taskReminderEnabled = prefs[KEY_TASK_REMINDER_ENABLED] ?: false,
            taskReminderHour = UserPreferences.clampHour(prefs[KEY_TASK_REMINDER_HOUR] ?: 8),
            taskReminderMinute = UserPreferences.clampMinute(prefs[KEY_TASK_REMINDER_MINUTE] ?: 0),
            journalReminderEnabled = prefs[KEY_JOURNAL_REMINDER_ENABLED] ?: false,
            journalReminderHour = UserPreferences.clampHour(prefs[KEY_JOURNAL_REMINDER_HOUR] ?: 21),
            journalReminderMinute = UserPreferences.clampMinute(prefs[KEY_JOURNAL_REMINDER_MINUTE] ?: 0),
            driveConnected = prefs[KEY_DRIVE_CONNECTED] ?: false,
            driveRootFolderId = prefs[KEY_DRIVE_ROOT_FOLDER_ID],
            lastDriveSyncTs = prefs[KEY_LAST_DRIVE_SYNC_TS],
            lastDriveSyncError = prefs[KEY_LAST_DRIVE_SYNC_ERROR],
            driveUsedBytes = prefs[KEY_DRIVE_USED_BYTES],
            driveLimitBytes = prefs[KEY_DRIVE_LIMIT_BYTES],
            screenEnabled = prefs[KEY_STREAM_SCREEN_ENABLED] ?: true,
            appSessionEnabled = prefs[KEY_STREAM_APP_SESSION_ENABLED] ?: true,
            sleepEnabled = prefs[KEY_STREAM_SLEEP_ENABLED] ?: true,
            stepsEnabled = prefs[KEY_STREAM_STEPS_ENABLED] ?: true,
            sleepWakeupReminderEnabled = prefs[KEY_SLEEP_WAKEUP_REMINDER_ENABLED] ?: true,
            lastSleepWakeupPromptDate = prefs[KEY_LAST_SLEEP_WAKEUP_PROMPT_DATE]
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

    suspend fun setUserProfile(name: String, tags: Set<String>) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_USER_NAME] = name.trim()
            prefs[KEY_MOTIVATION_TAGS] = tags
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_COMPLETED] = completed
        }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_APP_LOCK_ENABLED] = enabled
        }
    }

    suspend fun setTaskReminder(enabled: Boolean, hour: Int, minute: Int) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_TASK_REMINDER_ENABLED] = enabled
            prefs[KEY_TASK_REMINDER_HOUR] = UserPreferences.clampHour(hour)
            prefs[KEY_TASK_REMINDER_MINUTE] = UserPreferences.clampMinute(minute)
        }
    }

    suspend fun setJournalReminder(enabled: Boolean, hour: Int, minute: Int) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_JOURNAL_REMINDER_ENABLED] = enabled
            prefs[KEY_JOURNAL_REMINDER_HOUR] = UserPreferences.clampHour(hour)
            prefs[KEY_JOURNAL_REMINDER_MINUTE] = UserPreferences.clampMinute(minute)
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
            EventStreams.SLEEP_API -> KEY_STREAM_SLEEP_ENABLED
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

    suspend fun setSleepEnabled(enabled: Boolean) =
        setStreamEnabled(EventStreams.SLEEP_API, enabled)

    suspend fun setStepsEnabled(enabled: Boolean) =
        setStreamEnabled(EventStreams.STEPS, enabled)

    suspend fun setSleepWakeupReminderEnabled(enabled: Boolean) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_SLEEP_WAKEUP_REMINDER_ENABLED] = enabled
        }
    }

    suspend fun recordSleepWakeupPromptDate(nightDate: String) {
        context.lifeOsDataStore.edit { prefs ->
            prefs[KEY_LAST_SLEEP_WAKEUP_PROMPT_DATE] = nightDate
        }
    }

    private companion object {
        val KEY_DAY_CUTOFF_HOUR = intPreferencesKey("day_cutoff_hour")
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_AMOLED_DARK = booleanPreferencesKey("amoled_dark")
        val KEY_USER_NAME = stringPreferencesKey("user_name")
        val KEY_MOTIVATION_TAGS = stringSetPreferencesKey("motivation_tags")
        val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val KEY_APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val KEY_TASK_REMINDER_ENABLED = booleanPreferencesKey("task_reminder_enabled")
        val KEY_TASK_REMINDER_HOUR = intPreferencesKey("task_reminder_hour")
        val KEY_TASK_REMINDER_MINUTE = intPreferencesKey("task_reminder_minute")
        val KEY_JOURNAL_REMINDER_ENABLED = booleanPreferencesKey("journal_reminder_enabled")
        val KEY_JOURNAL_REMINDER_HOUR = intPreferencesKey("journal_reminder_hour")
        val KEY_JOURNAL_REMINDER_MINUTE = intPreferencesKey("journal_reminder_minute")
        val KEY_DRIVE_CONNECTED = booleanPreferencesKey("drive_connected")
        val KEY_DRIVE_ROOT_FOLDER_ID = stringPreferencesKey("drive_root_folder_id")
        val KEY_LAST_DRIVE_SYNC_TS = longPreferencesKey("last_drive_sync_ts")
        val KEY_LAST_DRIVE_SYNC_ERROR = stringPreferencesKey("last_drive_sync_error")
        val KEY_DRIVE_USED_BYTES = longPreferencesKey("drive_used_bytes")
        val KEY_DRIVE_LIMIT_BYTES = longPreferencesKey("drive_limit_bytes")
        val KEY_STREAM_SCREEN_ENABLED = booleanPreferencesKey("stream_screen_enabled")
        val KEY_STREAM_APP_SESSION_ENABLED = booleanPreferencesKey("stream_app_session_enabled")
        val KEY_STREAM_SLEEP_ENABLED = booleanPreferencesKey("stream_sleep_enabled")
        val KEY_STREAM_STEPS_ENABLED = booleanPreferencesKey("stream_steps_enabled")
        val KEY_SLEEP_WAKEUP_REMINDER_ENABLED = booleanPreferencesKey("sleep_wakeup_reminder_enabled")
        val KEY_LAST_SLEEP_WAKEUP_PROMPT_DATE = stringPreferencesKey("last_sleep_wakeup_prompt_date")
    }
}
