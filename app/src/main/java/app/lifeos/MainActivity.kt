package app.lifeos

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lifeos.collectors.usage.UsageWorkScheduler
import app.lifeos.core.prefs.ThemeMode
import app.lifeos.features.sleep.SleepNotificationHelper
import app.lifeos.security.BiometricAuthHelper
import app.lifeos.sync.DriveSyncNotificationHelper
import app.lifeos.ui.lock.LockScreen
import app.lifeos.ui.lock.LockViewModel
import app.lifeos.ui.navigation.LifeOsAppShell
import app.lifeos.ui.settings.MoreViewModel
import app.lifeos.ui.theme.LifeOsTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var usageWorkScheduler: UsageWorkScheduler

    private val lockViewModel: LockViewModel by viewModels()
    private val moreViewModel: MoreViewModel by viewModels()
    private var isPromptShowing: Boolean = false
    private var pendingEditSleepDate by mutableStateOf<String?>(null)
    private var pendingOpenDriveBackup by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Enforce FLAG_SECURE before any UI renders (blocks screenshots & Recents previews).
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        extractNotificationDeepLinks(intent)

        setContent {
            val lockUiState by lockViewModel.uiState.collectAsStateWithLifecycle()
            val userPreferences by moreViewModel.preferences.collectAsStateWithLifecycle()

            val darkTheme = when (userPreferences.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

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

            LifeOsTheme(
                darkTheme = darkTheme,
                amoledDark = userPreferences.amoledDark
            ) {
                if (lockUiState.isLocked) {
                    LockScreen(
                        uiState = lockUiState,
                        onUnlockClick = { launchBiometricPrompt() }
                    )
                } else {
                    LifeOsAppShell(
                        userPreferences = userPreferences,
                        biometricCapability = lockUiState.capability,
                        onSelectDayCutoffHour = moreViewModel::setDayCutoffHour,
                        onSelectThemeMode = moreViewModel::setThemeMode,
                        onToggleAmoledDark = moreViewModel::setAmoledDark,
                        onSelectSleepMorningTime = moreViewModel::setSleepMorningTime,
                        onSelectSleepMiddayTime = moreViewModel::setSleepMiddayTime,
                        onToggleStream = moreViewModel::setStreamEnabled,
                        pendingEditSleepDate = pendingEditSleepDate,
                        onConsumeEditSleepDate = { pendingEditSleepDate = null },
                        pendingOpenDriveBackup = pendingOpenDriveBackup,
                        onConsumeOpenDriveBackup = { pendingOpenDriveBackup = false },
                        onLockNow = lockViewModel::onManualLock
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractNotificationDeepLinks(intent)
    }

    override fun onStart() {
        super.onStart()
        val capability = BiometricAuthHelper.checkCapability(applicationContext)
        lockViewModel.updateCapability(capability)
        lockViewModel.onForegrounded(nowMs = SystemClock.elapsedRealtime())
        usageWorkScheduler.enqueueImmediateCatchUp()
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

    private fun extractNotificationDeepLinks(intent: Intent?) {
        if (intent == null) return

        val date = intent.getStringExtra(SleepNotificationHelper.EXTRA_EDIT_SLEEP_DATE)
        if (!date.isNullOrBlank()) {
            pendingEditSleepDate = date
            intent.removeExtra(SleepNotificationHelper.EXTRA_EDIT_SLEEP_DATE)
        }

        if (intent.getBooleanExtra(DriveSyncNotificationHelper.EXTRA_OPEN_DRIVE_BACKUP, false)) {
            pendingOpenDriveBackup = true
            intent.removeExtra(DriveSyncNotificationHelper.EXTRA_OPEN_DRIVE_BACKUP)
        }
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
