package app.lifeos

import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lifeos.collectors.usage.UsageWorkScheduler
import app.lifeos.core.motivation.MotivationEngine
import app.lifeos.core.prefs.ThemeMode
import app.lifeos.features.journal.JournalReminderWorker
import app.lifeos.features.sleep.SleepWakeupNotifier
import app.lifeos.security.BiometricAuthHelper
import app.lifeos.sync.DriveSyncNotificationHelper
import app.lifeos.ui.lock.LockScreen
import app.lifeos.ui.lock.LockViewModel
import app.lifeos.ui.navigation.LifeOsAppShell
import app.lifeos.ui.onboarding.OnboardingScreen
import app.lifeos.ui.settings.MoreViewModel
import app.lifeos.ui.theme.LifeOsColors
import app.lifeos.ui.theme.LifeOsTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var usageWorkScheduler: UsageWorkScheduler

    private val lockViewModel: LockViewModel by viewModels()
    private val moreViewModel: MoreViewModel by viewModels()
    private var isPromptShowing: Boolean = false
    private var pendingOpenDriveBackup by mutableStateOf(false)
    private var pendingOpenSleepConfirmDate by mutableStateOf<String?>(null)
    private var pendingOpenJournal by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Enforce FLAG_SECURE before any UI renders (blocks screenshots & Recents previews).
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        requestHighestRefreshRate()
        enableEdgeToEdge()
        extractNotificationDeepLinks(intent)

        setContent {
            val lockUiState by lockViewModel.uiState.collectAsStateWithLifecycle()
            val userPreferences by moreViewModel.preferences.collectAsStateWithLifecycle()

            val darkTheme = when (userPreferences.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM, ThemeMode.DARK -> true
            }

            var showOpeningSplash by rememberSaveable { mutableStateOf(true) }

            LaunchedEffect(Unit) {
                delay(1_150L)
                showOpeningSplash = false
            }

            LaunchedEffect(
                userPreferences.appLockEnabled,
                lockUiState.isLocked,
                lockUiState.pendingAutoPrompt,
                lockUiState.capability
            ) {
                if (
                    userPreferences.appLockEnabled &&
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
                Box(modifier = Modifier.fillMaxSize()) {
                    when {
                        userPreferences.appLockEnabled && lockUiState.isLocked -> {
                            LockScreen(
                                uiState = lockUiState,
                                onUnlockClick = { launchBiometricPrompt() }
                            )
                        }

                        !userPreferences.onboardingCompleted -> {
                            OnboardingScreen(
                                initialName = userPreferences.userName,
                                initialTags = userPreferences.motivationTags,
                                onCompleteOnboarding = { name, tags ->
                                    moreViewModel.updateUserProfile(name, tags)
                                    moreViewModel.completeOnboarding()
                                    usageWorkScheduler.enqueueImmediateCatchUp()
                                }
                            )
                        }

                        else -> {
                            LifeOsAppShell(
                                userPreferences = userPreferences,
                                biometricCapability = lockUiState.capability,
                                onToggleAppLock = moreViewModel::setAppLockEnabled,
                                onUpdateProfile = moreViewModel::updateUserProfile,
                                onToggleStream = moreViewModel::setStreamEnabled,
                                onToggleSleepWakeupReminder = moreViewModel::setSleepWakeupReminderEnabled,
                                pendingOpenDriveBackup = pendingOpenDriveBackup,
                                onConsumeOpenDriveBackup = { pendingOpenDriveBackup = false },
                                pendingOpenSleepConfirmDate = pendingOpenSleepConfirmDate,
                                onConsumeOpenSleepConfirmDate = { pendingOpenSleepConfirmDate = null },
                                pendingOpenJournal = pendingOpenJournal,
                                onConsumeOpenJournal = { pendingOpenJournal = false }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = showOpeningSplash && userPreferences.onboardingCompleted &&
                            !(userPreferences.appLockEnabled && lockUiState.isLocked),
                        enter = fadeIn(animationSpec = tween(180)),
                        exit = fadeOut(animationSpec = tween(320, easing = FastOutSlowInEasing))
                    ) {
                        OpeningMotivationOverlay(
                            userName = userPreferences.userName,
                            motivationTags = userPreferences.motivationTags,
                            onDismiss = { showOpeningSplash = false }
                        )
                    }
                }
            }
        }
    }

    private fun requestHighestRefreshRate() {
        val displayManager = getSystemService(DisplayManager::class.java) ?: return
        val display = displayManager.getDisplay(Display.DEFAULT_DISPLAY) ?: return
        val currentMode = display.mode ?: return
        val highestMode = display.supportedModes
            .filter {
                it.physicalWidth == currentMode.physicalWidth &&
                    it.physicalHeight == currentMode.physicalHeight
            }
            .maxByOrNull { it.refreshRate }
            ?: return

        window.attributes = window.attributes.apply {
            preferredDisplayModeId = highestMode.modeId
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

        if (intent.getBooleanExtra(DriveSyncNotificationHelper.EXTRA_OPEN_DRIVE_BACKUP, false)) {
            pendingOpenDriveBackup = true
            intent.removeExtra(DriveSyncNotificationHelper.EXTRA_OPEN_DRIVE_BACKUP)
        }
        val confirmDate = intent.getStringExtra(SleepWakeupNotifier.EXTRA_EDIT_SLEEP_DATE)
        if (!confirmDate.isNullOrBlank()) {
            pendingOpenSleepConfirmDate = confirmDate
            intent.removeExtra(SleepWakeupNotifier.EXTRA_EDIT_SLEEP_DATE)
        }
        if (intent.getBooleanExtra(JournalReminderWorker.EXTRA_OPEN_JOURNAL, false)) {
            pendingOpenJournal = true
            intent.removeExtra(JournalReminderWorker.EXTRA_OPEN_JOURNAL)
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

@Composable
private fun OpeningMotivationOverlay(
    userName: String,
    motivationTags: Set<String>,
    onDismiss: () -> Unit
) {
    val scale = remember { Animatable(0.90f) }
    LaunchedEffect(Unit) {
        scale.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
        )
    }

    val greeting = remember(userName) { MotivationEngine.greetingNow(userName) }
    val slogan = remember(motivationTags) { MotivationEngine.sloganForDay(motivationTags) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF0A1424),
                        LifeOsColors.Canvas,
                        LifeOsColors.Canvas
                    )
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .border(
                        width = 2.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(LifeOsColors.Cyan, LifeOsColors.Indigo)
                        ),
                        shape = CircleShape
                    )
                    .background(LifeOsColors.SurfaceCard),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.life_os_logo),
                    contentDescription = "Life OS",
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = greeting,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = LifeOsColors.TextPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = slogan,
                style = MaterialTheme.typography.bodyMedium,
                lineHeight = 22.sp,
                color = LifeOsColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(LifeOsColors.SurfaceCard.copy(alpha = 0.72f))
                    .border(1.dp, LifeOsColors.HairlineBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            )
        }
    }
}
