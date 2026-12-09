package app.lifeos.spikef.ui

import androidx.lifecycle.ViewModel
import app.lifeos.spikef.domain.LockPolicy
import app.lifeos.spikef.domain.LockState
import app.lifeos.spikef.domain.LockTimeoutMode
import app.lifeos.spikef.security.BiometricCapability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class SpikeFLogEntry(
    val id: Long,
    val timestamp: String,
    val message: String
)

data class SpikeFUiState(
    val lockState: LockState = LockState(),
    val flagSecureEnabled: Boolean = true,
    val capability: BiometricCapability = BiometricCapability.UNKNOWN,
    val lastAuthMessage: String = "Locked — authenticate to view content.",
    val eventLog: List<SpikeFLogEntry> = emptyList(),
    val pendingAutoPrompt: Boolean = true
) {
    val isLocked: Boolean
        get() = lockState.isLocked
}

class SpikeFViewModel(
    private val zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() },
    private val wallClockProvider: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    private val timeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)

    private var nextLogId = 1L

    private val _uiState = MutableStateFlow(
        SpikeFUiState(
            eventLog = listOf(createLogEntry("Cold launch — app started locked (timeout: 60s)."))
        )
    )
    val uiState: StateFlow<SpikeFUiState> = _uiState.asStateFlow()

    fun updateCapability(capability: BiometricCapability) {
        _uiState.update { state ->
            if (state.capability == capability) {
                state
            } else {
                state.copy(
                    capability = capability,
                    eventLog = appendLog(state.eventLog, "Capability: ${capability.label}")
                )
            }
        }
    }

    fun consumeAutoPrompt() {
        _uiState.update { it.copy(pendingAutoPrompt = false) }
    }

    fun onAuthSuccess() {
        _uiState.update { state ->
            val updatedLock = LockPolicy.onUnlockSucceeded(state.lockState)
            state.copy(
                lockState = updatedLock,
                pendingAutoPrompt = false,
                lastAuthMessage = "Unlocked via biometric / device credential.",
                eventLog = appendLog(state.eventLog, "Auth succeeded — unlocked.")
            )
        }
    }

    fun onAuthFailure() {
        _uiState.update { state ->
            state.copy(
                lastAuthMessage = "Biometric not recognized — try again or use PIN.",
                eventLog = appendLog(state.eventLog, "Auth failed (biometric not recognized).")
            )
        }
    }

    fun onAuthError(errorCode: Int, errString: CharSequence) {
        val message = "Auth error ($errorCode): $errString"
        _uiState.update { state ->
            state.copy(
                pendingAutoPrompt = false,
                lastAuthMessage = message,
                eventLog = appendLog(state.eventLog, message)
            )
        }
    }

    fun onManualLock() {
        _uiState.update { state ->
            val updatedLock = LockPolicy.onManualLock(state.lockState)
            state.copy(
                lockState = updatedLock,
                pendingAutoPrompt = false,
                lastAuthMessage = "Locked manually. Tap Unlock to authenticate.",
                eventLog = appendLog(state.eventLog, "Manual lock triggered.")
            )
        }
    }

    fun onToggleFlagSecure(enabled: Boolean) {
        _uiState.update { state ->
            if (state.flagSecureEnabled == enabled) {
                state
            } else {
                val label = if (enabled) "ON" else "OFF"
                state.copy(
                    flagSecureEnabled = enabled,
                    eventLog = appendLog(state.eventLog, "FLAG_SECURE toggled $label.")
                )
            }
        }
    }

    fun onSelectTimeoutMode(mode: LockTimeoutMode) {
        _uiState.update { state ->
            if (state.lockState.timeoutMode == mode) {
                state
            } else {
                val updatedLock = LockPolicy.onTimeoutModeChanged(state.lockState, mode)
                state.copy(
                    lockState = updatedLock,
                    eventLog = appendLog(state.eventLog, "Background re-lock timeout set to ${mode.label}.")
                )
            }
        }
    }

    fun onBackgrounded(isChangingConfigurations: Boolean, nowMs: Long) {
        _uiState.update { state ->
            val updatedLock = LockPolicy.onBackgrounded(
                state = state.lockState,
                isChangingConfigurations = isChangingConfigurations,
                nowMs = nowMs
            )
            val logEntry = when {
                isChangingConfigurations -> "onStop (configuration change) — lock timer ignored."
                state.lockState.isLocked -> null
                else -> "App backgrounded — timer started."
            }
            state.copy(
                lockState = updatedLock,
                eventLog = if (logEntry != null) appendLog(state.eventLog, logEntry) else state.eventLog
            )
        }
    }

    fun onForegrounded(nowMs: Long) {
        _uiState.update { state ->
            val result = LockPolicy.onForegrounded(
                state = state.lockState,
                nowMs = nowMs
            )
            val elapsedSec = result.elapsedBackgroundMs?.let {
                String.format(Locale.US, "%.1fs", it / 1_000.0)
            }

            when {
                result.didRelock -> state.copy(
                    lockState = result.state,
                    pendingAutoPrompt = true,
                    lastAuthMessage = "Re-locked after $elapsedSec in background.",
                    eventLog = appendLog(
                        state.eventLog,
                        "Foregrounded after $elapsedSec (>= ${state.lockState.timeoutMode.label}) — re-locked."
                    )
                )

                elapsedSec != null -> state.copy(
                    lockState = result.state,
                    eventLog = appendLog(
                        state.eventLog,
                        "Foregrounded after $elapsedSec (< ${state.lockState.timeoutMode.label}) — stayed unlocked."
                    )
                )

                else -> state.copy(lockState = result.state)
            }
        }
    }

    private fun appendLog(
        current: List<SpikeFLogEntry>,
        message: String
    ): List<SpikeFLogEntry> {
        val next = current + createLogEntry(message)
        return if (next.size > MAX_LOG_ENTRIES) next.takeLast(MAX_LOG_ENTRIES) else next
    }

    private fun createLogEntry(message: String): SpikeFLogEntry {
        val formattedTime = Instant.ofEpochMilli(wallClockProvider())
            .atZone(zoneIdProvider())
            .format(timeFormatter)
        return SpikeFLogEntry(
            id = nextLogId++,
            timestamp = formattedTime,
            message = message
        )
    }

    private companion object {
        const val MAX_LOG_ENTRIES = 50
    }
}
