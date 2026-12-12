package app.lifeos.ui.onboarding

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lifeos.R
import app.lifeos.collectors.health.HealthConnectReader
import app.lifeos.collectors.sleep.SleepApiRegistrar
import app.lifeos.core.motivation.MotivationEngine
import app.lifeos.core.permissions.DeviceHealthChecker
import app.lifeos.ui.theme.LifeOsColors
import app.lifeos.ui.theme.pressScaleClickable
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    initialName: String,
    initialTags: Set<String>,
    onCompleteOnboarding: (name: String, tags: Set<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var userName by rememberSaveable { mutableStateOf(initialName) }
    var selectedTags by rememberSaveable {
        mutableStateOf(
            if (initialTags.isEmpty()) setOf("deep_focus", "sleep_recovery") else initialTags
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0E1022),
                        LifeOsColors.Canvas,
                        LifeOsColors.Canvas
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            // Top step indicator pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(LifeOsColors.Indigo)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (step >= 1) LifeOsColors.Violet else LifeOsColors.TrackSurface
                        )
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val forward = targetState > initialState
                    (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { w ->
                        if (forward) w / 3 else -w / 3
                    } + fadeIn(tween(220))).togetherWith(
                        slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { w ->
                            if (forward) -w / 3 else w / 3
                        } + fadeOut(tween(180))
                    )
                },
                label = "onboardingStep",
                modifier = Modifier.weight(1f)
            ) { currentStep ->
                if (currentStep == 0) {
                    ProfileStepContent(
                        userName = userName,
                        onNameChange = { userName = it },
                        selectedTags = selectedTags,
                        onToggleTag = { tagId ->
                            selectedTags = if (tagId in selectedTags) {
                                selectedTags - tagId
                            } else {
                                (selectedTags + tagId).take(3).toSet()
                            }
                        },
                        onContinue = { step = 1 }
                    )
                } else {
                    PermissionsStepContent(
                        onBack = { step = 0 },
                        onFinish = { onCompleteOnboarding(userName, selectedTags) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileStepContent(
    userName: String,
    onNameChange: (String) -> Unit,
    selectedTags: Set<String>,
    onToggleTag: (String) -> Unit,
    onContinue: () -> Unit
) {
    val greeting = remember(userName) { MotivationEngine.greetingNow(userName) }
    val previewSlogan = remember(selectedTags) { MotivationEngine.sloganForDay(selectedTags) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .border(1.dp, LifeOsColors.HairlineBorder, CircleShape)
                    .background(LifeOsColors.SurfaceCard),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.life_os_logo),
                    contentDescription = "Life OS Logo",
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                )
            }
            Column {
                Text(
                    text = "Welcome to Life OS",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = LifeOsColors.TextPrimary
                )
                Text(
                    text = "Private telemetry. Calm focus. Zero clutter.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LifeOsColors.TextSecondary
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "WHAT SHOULD WE CALL YOU?",
                style = MaterialTheme.typography.labelMedium,
                color = LifeOsColors.TextSecondary
            )
            OutlinedTextField(
                value = userName,
                onValueChange = { if (it.length <= 28) onNameChange(it) },
                placeholder = { Text("Your first name (optional)", color = LifeOsColors.TextSecondary) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LifeOsColors.Indigo,
                    unfocusedBorderColor = LifeOsColors.HairlineBorder,
                    focusedContainerColor = LifeOsColors.SurfaceCard,
                    unfocusedContainerColor = LifeOsColors.SurfaceCard,
                    focusedTextColor = LifeOsColors.TextPrimary,
                    unfocusedTextColor = LifeOsColors.TextPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "CHOOSE UP TO 3 FOCUS PRIORITIES",
                style = MaterialTheme.typography.labelMedium,
                color = LifeOsColors.TextSecondary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MotivationEngine.AVAILABLE_TAGS.forEach { option ->
                    val selected = option.id in selectedTags
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) Color(0xFF1A1D3D) else LifeOsColors.SurfaceCard,
                        border = BorderStroke(
                            1.dp,
                            if (selected) LifeOsColors.Indigo else LifeOsColors.HairlineBorder
                        ),
                        modifier = Modifier.pressScaleClickable { onToggleTag(option.id) }
                    ) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) Color(0xFFE0E2FF) else LifeOsColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }

        // Live daily slogan preview card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = LifeOsColors.SurfaceCard,
            border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "YOUR OPENING PULSE",
                    style = MaterialTheme.typography.labelSmall,
                    color = LifeOsColors.Violet
                )
                Text(
                    text = greeting,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = LifeOsColors.TextPrimary
                )
                Text(
                    text = previewSlogan,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LifeOsColors.TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f, fill = false))

        Button(
            onClick = onContinue,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = LifeOsColors.Indigo,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text(
                text = "Continue to Sensors & Access",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun PermissionsStepContent(
    onBack: () -> Unit,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var healthStatus by remember { mutableStateOf(DeviceHealthChecker.check(context)) }
    val hcReader = remember { HealthConnectReader(context.applicationContext) }
    var sdkStatus by remember { mutableIntStateOf(HealthConnectClient.getSdkStatus(context)) }
    var hcGranted by remember { mutableStateOf(false) }

    fun refreshStates() {
        healthStatus = DeviceHealthChecker.check(context)
        sdkStatus = HealthConnectClient.getSdkStatus(context)
        if (sdkStatus == HealthConnectClient.SDK_AVAILABLE) {
            scope.launch { hcGranted = hcReader.hasAllPermissions() }
        }
    }

    LaunchedEffect(Unit) {
        refreshStates()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshStates()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hcPermissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        hcGranted = HealthConnectReader.REQUIRED_PERMISSIONS.all { it in granted }
    }

    val activityRecognitionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) SleepApiRegistrar.registerIfPermitted(context)
        refreshStates()
    }

    val hcReady = sdkStatus == HealthConnectClient.SDK_AVAILABLE && hcGranted
    val hcNeedsInstall = sdkStatus == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Connect Your Signals",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = LifeOsColors.TextPrimary
        )
        Text(
            text = "Works on any Android phone. Link Health Connect so Samsung Health, Google Fit, or Fitbit steps & sleep stay exact instead of drifting.",
            style = MaterialTheme.typography.bodySmall,
            color = LifeOsColors.TextSecondary
        )

        PermissionCard(
            icon = Icons.Rounded.FavoriteBorder,
            accent = LifeOsColors.Emerald,
            title = "Health Connect (Steps & Sleep)",
            subtitle = when {
                hcReady -> "Connected. Syncing Steps & Sleep directly from Health Connect."
                hcNeedsInstall -> "Install or update Health Connect from Play Store to sync Samsung Health, Google Fit, or Fitbit."
                sdkStatus == HealthConnectClient.SDK_AVAILABLE -> "Tap to grant Steps & Sleep read permissions."
                else -> "Health Connect unavailable on this Android build; fallback phone sensors will be used."
            },
            actionLabel = when {
                hcReady -> "Granted"
                hcNeedsInstall -> "Get App"
                sdkStatus == HealthConnectClient.SDK_AVAILABLE -> "Allow"
                else -> "Fallback"
            },
            isReady = hcReady,
            onAction = {
                when {
                    hcNeedsInstall -> {
                        val pkg = "com.google.android.apps.healthdata"
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
                            )
                        }.onFailure {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://play.google.com/store/apps/details?id=$pkg")
                                )
                            )
                        }
                    }

                    sdkStatus == HealthConnectClient.SDK_AVAILABLE -> {
                        hcPermissionLauncher.launch(HealthConnectReader.REQUIRED_PERMISSIONS)
                    }
                }
            }
        )

        PermissionCard(
            icon = Icons.Rounded.PhoneAndroid,
            accent = LifeOsColors.Amber,
            title = "App Usage Access",
            subtitle = if (healthStatus.hasUsageAccess) {
                "Screen time and app usage breakdown active."
            } else {
                "Required to read Screen Time and daily top apps locally."
            },
            actionLabel = if (healthStatus.hasUsageAccess) "Granted" else "Grant",
            isReady = healthStatus.hasUsageAccess,
            onAction = { DeviceHealthChecker.openUsageAccessSettings(context) }
        )

        PermissionCard(
            icon = Icons.AutoMirrored.Rounded.DirectionsRun,
            accent = LifeOsColors.Indigo,
            title = "Activity Recognition (Sleep API)",
            subtitle = if (healthStatus.hasActivityRecognition) {
                "Passive bedtime & wake classification active."
            } else {
                "Enables passive sleep estimation and step sensor backup."
            },
            actionLabel = if (healthStatus.hasActivityRecognition) "Granted" else "Allow",
            isReady = healthStatus.hasActivityRecognition,
            onAction = {
                activityRecognitionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
            }
        )

        PermissionCard(
            icon = Icons.Rounded.BatteryChargingFull,
            accent = LifeOsColors.Violet,
            title = "Unrestricted Background Sync",
            subtitle = if (healthStatus.isIgnoringBatteryOptimizations) {
                "Battery unrestricted so Drive sync & rollups run reliably."
            } else {
                "Recommended so Android does not pause background telemetry or Drive sync."
            },
            actionLabel = if (healthStatus.isIgnoringBatteryOptimizations) "Ready" else "Allow",
            isReady = healthStatus.isIgnoringBatteryOptimizations,
            onAction = { DeviceHealthChecker.openBatteryOptimizationSettings(context) }
        )

        Spacer(modifier = Modifier.weight(1f, fill = false))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) {
                Text("Back", color = LifeOsColors.TextSecondary)
            }
            Button(
                onClick = onFinish,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LifeOsColors.Indigo,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
            ) {
                Text(
                    text = "Enter Life OS",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    actionLabel: String,
    isReady: Boolean,
    onAction: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = LifeOsColors.SurfaceCard,
        border = BorderStroke(
            1.dp,
            if (isReady) LifeOsColors.Emerald.copy(alpha = 0.35f) else LifeOsColors.HairlineBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isReady) Icons.Rounded.CheckCircle else icon,
                    contentDescription = null,
                    tint = if (isReady) LifeOsColors.Emerald else accent,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = LifeOsColors.TextPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = LifeOsColors.TextSecondary
                )
            }

            OutlinedButton(
                onClick = onAction,
                shape = RoundedCornerShape(50),
                border = BorderStroke(
                    1.dp,
                    if (isReady) LifeOsColors.Emerald.copy(alpha = 0.5f) else accent.copy(alpha = 0.65f)
                )
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isReady) LifeOsColors.Emerald else accent
                )
            }
        }
    }
}
