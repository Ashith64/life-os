package app.lifeos.core.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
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
    val amoledDark: Boolean = false
) {
    val formattedCutoffHour: String
        get() = formatCutoffHour(dayCutoffHour)

    companion object {
        const val MIN_CUTOFF_HOUR = 0
        const val MAX_CUTOFF_HOUR = 23

        fun clampCutoffHour(hour: Int): Int =
            hour.coerceIn(MIN_CUTOFF_HOUR, MAX_CUTOFF_HOUR)

        fun formatCutoffHour(hour: Int): String =
            String.format(Locale.US, "%02d:00", clampCutoffHour(hour))
    }
}

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {

    val preferences: Flow<UserPreferences> = context.lifeOsDataStore.data.map { prefs ->
        val storedCutoff = prefs[KEY_DAY_CUTOFF_HOUR] ?: DayCutoff.DEFAULT_CUTOFF_HOUR
        UserPreferences(
            dayCutoffHour = UserPreferences.clampCutoffHour(storedCutoff),
            themeMode = ThemeMode.fromStoredName(prefs[KEY_THEME_MODE]),
            amoledDark = prefs[KEY_AMOLED_DARK] ?: false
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

    private companion object {
        val KEY_DAY_CUTOFF_HOUR = intPreferencesKey("day_cutoff_hour")
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_AMOLED_DARK = booleanPreferencesKey("amoled_dark")
    }
}
