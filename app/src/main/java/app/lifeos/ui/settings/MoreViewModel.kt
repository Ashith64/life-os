package app.lifeos.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.prefs.ThemeMode
import app.lifeos.core.prefs.UserPreferences
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.features.sleep.SleepWorkScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MoreViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository,
    private val sleepWorkScheduler: SleepWorkScheduler
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = UserPreferences()
        )

    fun setDayCutoffHour(hour: Int) {
        viewModelScope.launch {
            preferencesRepository.setDayCutoffHour(hour)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setThemeMode(mode)
        }
    }

    fun setAmoledDark(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setAmoledDark(enabled)
        }
    }

    fun setSleepMorningTime(hour: Int, minute: Int) {
        viewModelScope.launch {
            preferencesRepository.setSleepMorningTime(hour, minute)
            val current = preferencesRepository.preferences.first()
            sleepWorkScheduler.reschedule(
                morningHour = current.sleepMorningHour,
                morningMinute = current.sleepMorningMinute,
                middayHour = current.sleepMiddayHour,
                middayMinute = current.sleepMiddayMinute
            )
        }
    }

    fun setSleepMiddayTime(hour: Int, minute: Int) {
        viewModelScope.launch {
            preferencesRepository.setSleepMiddayTime(hour, minute)
            val current = preferencesRepository.preferences.first()
            sleepWorkScheduler.reschedule(
                morningHour = current.sleepMorningHour,
                morningMinute = current.sleepMorningMinute,
                middayHour = current.sleepMiddayHour,
                middayMinute = current.sleepMiddayMinute
            )
        }
    }

    fun setStreamEnabled(stream: String, enabled: Boolean) {
        viewModelScope.launch {
            when (stream) {
                EventStreams.SCREEN -> preferencesRepository.setScreenEnabled(enabled)
                EventStreams.APP_SESSION -> preferencesRepository.setAppSessionEnabled(enabled)
                EventStreams.WEB -> preferencesRepository.setWebEnabled(enabled)
                EventStreams.SLEEP_API -> preferencesRepository.setSleepEnabled(enabled)
                EventStreams.NOTIF_COUNT -> preferencesRepository.setNotifCountEnabled(enabled)
                EventStreams.STEPS -> preferencesRepository.setStepsEnabled(enabled)
            }
        }
    }
}
