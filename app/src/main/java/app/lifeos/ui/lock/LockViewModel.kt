package app.lifeos.ui.lock

import androidx.lifecycle.ViewModel
import app.lifeos.security.BiometricCapability
import app.lifeos.security.LockPolicy
import app.lifeos.security.LockState
import app.lifeos.security.LockTimeoutMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import javax.inject.Inject

data class LockUiState(
    val lockState: LockState = LockState(),
    val capability: BiometricCapability = BiometricCapability.UNKNOWN,
    val statusMessage: String = "Unlock with fingerprint or device PIN.",
    val pendingAutoPrompt: Boolean = true
) {
    val isLocked: Boolean
        get() = lockState.isLocked
}

@HiltViewModel
class LockViewModel @Inject constructor() : ViewModel() {

    private val _uiState = MutableStateFlow(LockUiState())
    val uiState: StateFlow<LockUiState> = _uiState.asStateFlow()

    fun updateCapability(capability: BiometricCapability) {
        _uiState.update { state ->
            if (state.capability == capability) state else state.copy(capability = capability)
        }
    }

    fun consumeAutoPrompt() {
        _uiState.update { it.copy(pendingAutoPrompt = false) }
    }

    fun onAuthSuccess() {
        _uiState.update { state ->
            state.copy(
                lockState = LockPolicy.onUnlockSucceeded(state.lockState),
                pendingAutoPrompt = false,
                statusMessage = "Unlocked."
            )
        }
    }

    fun onAuthFailure() {
        _uiState.update { state ->
            state.copy(
                statusMessage = "Biometric not recognized. Try again or use device PIN."
            )
        }
    }

    fun onAuthError(errorCode: Int, errString: CharSequence) {
        _uiState.update { state ->
            state.copy(
                pendingAutoPrompt = false,
                statusMessage = "Authentication cancelled or failed ($errorCode): $errString"
            )
        }
    }

    fun onManualLock() {
        _uiState.update { state ->
            state.copy(
                lockState = LockPolicy.onManualLock(state.lockState),
                pendingAutoPrompt = false,
                statusMessage = "Locked. Tap Unlock to continue."
            )
        }
    }

    fun onSelectTimeoutMode(mode: LockTimeoutMode) {
        _uiState.update { state ->
            state.copy(
                lockState = LockPolicy.onTimeoutModeChanged(state.lockState, mode)
            )
        }
    }

    fun onBackgrounded(isChangingConfigurations: Boolean, nowMs: Long) {
        _uiState.update { state ->
            state.copy(
                lockState = LockPolicy.onBackgrounded(
                    state = state.lockState,
                    isChangingConfigurations = isChangingConfigurations,
                    nowMs = nowMs
                )
            )
        }
    }

    fun onForegrounded(nowMs: Long) {
        _uiState.update { state ->
            val result = LockPolicy.onForegrounded(
                state = state.lockState,
                nowMs = nowMs
            )
            if (result.didRelock) {
                val elapsedSec = result.elapsedBackgroundMs?.let {
                    String.format(Locale.US, "%.0fs", it / 1_000.0)
                } ?: "background"
                state.copy(
                    lockState = result.state,
                    pendingAutoPrompt = true,
                    statusMessage = "Locked after $elapsedSec in background."
                )
            } else {
                state.copy(lockState = result.state)
            }
        }
    }
}
