package app.lifeos.spikef.ui

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lifeos.spikef.security.BiometricAuthHelper

class MainActivity : FragmentActivity() {

    private val viewModel: SpikeFViewModel by viewModels()
    private var isPromptShowing: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Apply FLAG_SECURE immediately before rendering any content (including the lock screen).
        applyFlagSecure(viewModel.uiState.value.flagSecureEnabled)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()

            LaunchedEffect(uiState.flagSecureEnabled) {
                applyFlagSecure(uiState.flagSecureEnabled)
            }

            LaunchedEffect(uiState.isLocked, uiState.pendingAutoPrompt, uiState.capability) {
                if (uiState.isLocked && uiState.pendingAutoPrompt && uiState.capability.canAuthenticate) {
                    viewModel.consumeAutoPrompt()
                    launchBiometricPrompt()
                }
            }

            MaterialTheme(colorScheme = colorScheme) {
                SpikeFScreen(
                    uiState = uiState,
                    onUnlockClick = { launchBiometricPrompt() },
                    onManualLockClick = viewModel::onManualLock,
                    onToggleFlagSecure = viewModel::onToggleFlagSecure,
                    onSelectTimeoutMode = viewModel::onSelectTimeoutMode
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val capability = BiometricAuthHelper.checkCapability(applicationContext)
        viewModel.updateCapability(capability)
        viewModel.onForegrounded(nowMs = SystemClock.elapsedRealtime())
    }

    override fun onStop() {
        super.onStop()
        viewModel.onBackgrounded(
            isChangingConfigurations = isChangingConfigurations,
            nowMs = SystemClock.elapsedRealtime()
        )
    }

    override fun onDestroy() {
        isPromptShowing = false
        super.onDestroy()
    }

    private fun applyFlagSecure(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun launchBiometricPrompt() {
        if (isPromptShowing) return
        val capability = BiometricAuthHelper.checkCapability(applicationContext)
        viewModel.updateCapability(capability)
        if (!capability.canAuthenticate) return

        isPromptShowing = true
        BiometricAuthHelper.authenticate(
            activity = this,
            title = "Unlock Life OS Spike F",
            subtitle = "Use fingerprint or device PIN / pattern / password",
            onSuccess = {
                isPromptShowing = false
                viewModel.onAuthSuccess()
            },
            onFailure = {
                viewModel.onAuthFailure()
            },
            onError = { errorCode, errString ->
                isPromptShowing = false
                viewModel.onAuthError(errorCode, errString)
            }
        )
    }
}
