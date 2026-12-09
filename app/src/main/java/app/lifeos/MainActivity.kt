package app.lifeos

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lifeos.security.BiometricAuthHelper
import app.lifeos.ui.lock.LockScreen
import app.lifeos.ui.lock.LockViewModel
import app.lifeos.ui.navigation.LifeOsAppShell
import app.lifeos.ui.theme.LifeOsTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    private val lockViewModel: LockViewModel by viewModels()
    private var isPromptShowing: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Enforce FLAG_SECURE before any UI renders (blocks screenshots & Recents previews).
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()

        setContent {
            val lockUiState by lockViewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(
                lockUiState.isLocked,
                lockUiState.pendingAutoPrompt,
                lockUiState.capability
            ) {
                if (
                    lockUiState.isLocked &&
                    lockUiState.pendingAutoPrompt &&
                    lockUiState.capability.canAuthenticate
                ) {
                    lockViewModel.consumeAutoPrompt()
                    launchBiometricPrompt()
                }
            }

            LifeOsTheme {
                if (lockUiState.isLocked) {
                    LockScreen(
                        uiState = lockUiState,
                        onUnlockClick = { launchBiometricPrompt() }
                    )
                } else {
                    LifeOsAppShell(
                        onLockNow = lockViewModel::onManualLock
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val capability = BiometricAuthHelper.checkCapability(applicationContext)
        lockViewModel.updateCapability(capability)
        lockViewModel.onForegrounded(nowMs = SystemClock.elapsedRealtime())
    }

    override fun onStop() {
        super.onStop()
        lockViewModel.onBackgrounded(
            isChangingConfigurations = isChangingConfigurations,
            nowMs = SystemClock.elapsedRealtime()
        )
    }

    override fun onDestroy() {
        isPromptShowing = false
        super.onDestroy()
    }

    private fun launchBiometricPrompt() {
        if (isPromptShowing) return
        val capability = BiometricAuthHelper.checkCapability(applicationContext)
        lockViewModel.updateCapability(capability)
        if (!capability.canAuthenticate) return

        isPromptShowing = true
        BiometricAuthHelper.authenticate(
            activity = this,
            title = "Unlock Life OS",
            subtitle = "Use fingerprint or device PIN / pattern / password",
            onSuccess = {
                isPromptShowing = false
                lockViewModel.onAuthSuccess()
            },
            onFailure = {
                lockViewModel.onAuthFailure()
            },
            onError = { errorCode, errString ->
                isPromptShowing = false
                lockViewModel.onAuthError(errorCode, errString)
            }
        )
    }
}
