package app.lifeos.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import android.content.Intent
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import app.lifeos.collectors.health.HealthConnectReader
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lifeos.collectors.sleep.SleepApiRegistrar
import app.lifeos.core.permissions.DeviceHealthChecker
import app.lifeos.security.BiometricCapability
import app.lifeos.ui.theme.LifeOsDimens
import app.lifeos.ui.theme.LifeOsGroupedShapes

private data class HealthCheckItem(
    val id: String,
    val title: String,
    val description: String,
    val statusLabel: String,
    val isReady: Boolean,
    val isStub: Boolean,
    val onClick: (() -> Unit)? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupHealthScreen(
    biometricCapability: BiometricCapability,
    driveConnected: Boolean,
    onOpenDriveBackup: () -> Unit,
    onOpenEncryption: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var healthStatus by remember(context) {
        mutableStateOf(DeviceHealthChecker.check(context))
    }
    var activityRecognitionDeniedOnce by remember { mutableStateOf(false) }
    var notificationsDeniedOnce by remember { mutableStateOf(false) }
    val hcReader = remember(context) { HealthConnectReader(context.applicationContext) }
    val hcAvailable = remember(hcReader) { hcReader.isAvailable() }
    var hcGranted by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(hcAvailable) {
        if (hcAvailable) {
            hcGranted = hcReader.hasAllPermissions()
        }
    }

    val healthConnectLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) { grantedPermissions ->
        val allGranted = HealthConnectReader.REQUIRED_PERMISSIONS.all { it in grantedPermissions }
        hcGranted = allGranted
        if (!allGranted) {
            runCatching {
                context.startActivity(
                    Intent("android.health.connect.action.MANAGE_HEALTH_PERMISSIONS")
                        .putExtra(Intent.EXTRA_PACKAGE_NAME, context.packageName)
                )
            }.onFailure {
                runCatching {
                    context.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
                }
            }
        }
    }

    val activityRecognitionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        healthStatus = DeviceHealthChecker.check(context)
        if (granted) {
            activityRecognitionDeniedOnce = false
            SleepApiRegistrar.registerIfPermitted(context)
        } else {
            val canAskAgain = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(
                    it,
                    Manifest.permission.ACTIVITY_RECOGNITION
                )
            } ?: false
            if (!canAskAgain && activityRecognitionDeniedOnce) {
                DeviceHealthChecker.openAppDetailsSettings(context)
            }
            activityRecognitionDeniedOnce = true
        }
    }

    val notificationsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        healthStatus = DeviceHealthChecker.check(context)
        if (granted) {
            notificationsDeniedOnce = false
        } else {
            val canAskAgain = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(
                    it,
                    Manifest.permission.POST_NOTIFICATIONS
                )
            } ?: false
            if (!canAskAgain && notificationsDeniedOnce) {
                DeviceHealthChecker.openAppDetailsSettings(context)
            }
            notificationsDeniedOnce = true
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val updated = DeviceHealthChecker.check(context)
                healthStatus = updated
                if (updated.hasActivityRecognition) {
                    SleepApiRegistrar.registerIfPermitted(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val stepsReady = healthStatus.hasStepCounterSensor && healthStatus.hasActivityRecognition
    val stepsStatusLabel = when {
        !healthStatus.hasStepCounterSensor -> "UNAVAILABLE"
        healthStatus.hasActivityRecognition -> "GRANTED"
        else -> "ACTION NEEDED"
    }
    val stepsDescription = when {
        !healthStatus.hasStepCounterSensor ->
            "Hardware step counter sensor is not available on this device."
        healthStatus.hasActivityRecognition ->
            "Collecting hardware step deltas during periodic usage syncs."
        else ->
            "Requires Activity Recognition permission to read the hardware step counter. Tap to grant."
    }

    val checks = listOf(
        HealthCheckItem(
            id = "biometric",
            title = "Biometric & Screen Lock",
            description = biometricCapability.label,
            statusLabel = if (biometricCapability.canAuthenticate) "GRANTED" else "ACTION NEEDED",
            isReady = biometricCapability.canAuthenticate,
            isStub = false
        ),
        HealthCheckItem(
            id = "usage_access",
            title = "Usage Access (Screen Time)",
            description = if (healthStatus.hasUsageAccess) {
                "Collecting app sessions and screen unlocks. Tap to review in Settings."
            } else {
                "Required to collect app sessions and screen unlocks. Tap to grant in Settings."
            },
            statusLabel = if (healthStatus.hasUsageAccess) "GRANTED" else "ACTION NEEDED",
            isReady = healthStatus.hasUsageAccess,
            isStub = false,
            onClick = { DeviceHealthChecker.openUsageAccessSettings(context) }
        ),
        HealthCheckItem(
            id = "battery_unrestricted",
            title = "Unrestricted Battery",
            description = if (healthStatus.isIgnoringBatteryOptimizations) {
                "Battery optimizations disabled for reliable background collection. Tap to review."
            } else {
                "Prevents One UI from sleeping background WorkManager collectors. Tap to allow."
            },
            statusLabel = if (healthStatus.isIgnoringBatteryOptimizations) "GRANTED" else "ACTION NEEDED",
            isReady = healthStatus.isIgnoringBatteryOptimizations,
            isStub = false,
            onClick = { DeviceHealthChecker.openBatteryOptimizationSettings(context) }
        ),
        HealthCheckItem(
            id = "activity_recognition",
            title = "Activity Recognition (Sleep API)",
            description = if (healthStatus.hasActivityRecognition) {
                "Google Sleep API segment and classification updates active. Tap to review."
            } else {
                "Enables passive Sleep API segment and classification events. Tap to grant."
            },
            statusLabel = if (healthStatus.hasActivityRecognition) "GRANTED" else "ACTION NEEDED",
            isReady = healthStatus.hasActivityRecognition,
            isStub = false,
            onClick = {
                if (healthStatus.hasActivityRecognition) {
                    DeviceHealthChecker.openAppDetailsSettings(context)
                } else {
                    activityRecognitionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                }
            }
        ),
        HealthCheckItem(
            id = "sleep_notifications",
            title = "Sleep Notifications",
            description = if (healthStatus.hasPostNotifications) {
                "Allowed for morning Confirm/Edit prompts and midday reminders. Tap to review."
            } else {
                "Required for morning sleep Confirm/Edit notifications. Tap to grant."
            },
            statusLabel = if (healthStatus.hasPostNotifications) "GRANTED" else "ACTION NEEDED",
            isReady = healthStatus.hasPostNotifications,
            isStub = false,
            onClick = {
                if (healthStatus.hasPostNotifications) {
                    DeviceHealthChecker.openAppDetailsSettings(context)
                } else {
                    notificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        ),
        HealthCheckItem(
            id = "drive_backup",
            title = "Google Drive Backup",
            description = if (driveConnected) {
                "Automatic Wi-Fi + charging backup to LifeLog is active. Tap to manage."
            } else {
                "Connect Google Drive (drive.file scope) for automatic LifeLog backup. Tap to set up."
            },
            statusLabel = if (driveConnected) "CONNECTED" else "NOT CONNECTED",
            isReady = driveConnected,
            isStub = false,
            onClick = onOpenDriveBackup
        ),
        HealthCheckItem(
            id = "local_encryption",
            title = "Local Encryption",
            description = if (healthStatus.isEncryptionEnabled) {
                "On-device LifeLog files and Drive backups are encrypted with Tink. Tap to manage."
            } else {
                "Optional: enable Tink AES-256 encryption for local LifeLog files and Drive backups."
            },
            statusLabel = if (healthStatus.isEncryptionEnabled) "ENABLED" else "OFF",
            isReady = healthStatus.isEncryptionEnabled,
            isStub = false,
            onClick = onOpenEncryption
        ),
        HealthCheckItem(
            id = "accessibility_url",
            title = "Accessibility URL Reader",
            description = if (healthStatus.isAccessibilityServiceEnabled) {
                "Reading browser domains for Chrome and Samsung Internet (skips incognito & passwords)."
            } else {
                "Optional: enable in Accessibility Settings for best-effort Chrome & Samsung Internet domain tracking."
            },
            statusLabel = if (healthStatus.isAccessibilityServiceEnabled) "GRANTED" else "ACTION NEEDED",
            isReady = healthStatus.isAccessibilityServiceEnabled,
            isStub = false,
            onClick = { DeviceHealthChecker.openAccessibilitySettings(context) }
        ),
        HealthCheckItem(
            id = "notification_listener",
            title = "Notification Counter",
            description = if (healthStatus.isNotificationListenerEnabled) {
                "Counting posted notifications per app (counts only — never reads notification content)."
            } else {
                "Optional: grant Notification Access to record daily notification counts only."
            },
            statusLabel = if (healthStatus.isNotificationListenerEnabled) "GRANTED" else "ACTION NEEDED",
            isReady = healthStatus.isNotificationListenerEnabled,
            isStub = false,
            onClick = { DeviceHealthChecker.openNotificationListenerSettings(context) }
        ),
        HealthCheckItem(
            id = "health_connect",
            title = "Health Connect (Steps & Sleep)",
            description = when {
                !hcAvailable -> "Health Connect is not installed on this device; using phone sensors."
                hcGranted -> "Syncing Steps and Sleep directly from Health Connect / Samsung Health."
                else -> "Grant read access to Steps and Sleep so counts match Samsung Health. Tap to allow."
            },
            statusLabel = when {
                !hcAvailable -> "UNAVAILABLE"
                hcGranted -> "GRANTED"
                else -> "ACTION NEEDED"
            },
            isReady = hcGranted,
            isStub = !hcAvailable,
            onClick = if (hcAvailable) {
                {
                    if (hcGranted) {
                        scope.launch { hcGranted = hcReader.hasAllPermissions() }
                    } else {
                        healthConnectLauncher.launch(HealthConnectReader.REQUIRED_PERMISSIONS)
                    }
                }
            } else {
                null
            }
        ),
        HealthCheckItem(
            id = "daily_steps_sensor",
            title = "Daily Steps Sensor",
            description = stepsDescription,
            statusLabel = stepsStatusLabel,
            isReady = stepsReady,
            isStub = !healthStatus.hasStepCounterSensor,
            onClick = if (healthStatus.hasStepCounterSensor) {
                {
                    if (healthStatus.hasActivityRecognition) {
                        DeviceHealthChecker.openAppDetailsSettings(context)
                    } else {
                        activityRecognitionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                    }
                }
            } else {
                null
            }
        )
    )

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = "Setup Health Check",
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = LifeOsDimens.ScreenHorizontalPadding,
                vertical = 8.dp
            ),
            verticalArrangement = Arrangement.spacedBy(LifeOsDimens.GroupedCardGap)
        ) {
            item(key = "section_checks") {
                Text(
                    text = "PERMISSIONS & DEVICE READINESS",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp, bottom = 8.dp, start = 4.dp)
                )
            }

            itemsIndexed(
                items = checks,
                key = { _, item -> item.id }
            ) { index, item ->
                val shape = when {
                    checks.size == 1 -> LifeOsGroupedShapes.SingleItem
                    index == 0 -> LifeOsGroupedShapes.VerticalTop
                    index == checks.lastIndex -> LifeOsGroupedShapes.VerticalBottom
                    else -> LifeOsGroupedShapes.VerticalMiddle
                }
                HealthCheckCard(item = item, shape = shape)
            }
        }
    }
}

@Composable
private fun HealthCheckCard(
    item: HealthCheckItem,
    shape: Shape
) {
    val badgeBg = when {
        item.isReady -> MaterialTheme.colorScheme.secondaryContainer
        item.isStub -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.errorContainer
    }
    val badgeFg = when {
        item.isReady -> MaterialTheme.colorScheme.onSecondaryContainer
        item.isStub -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onErrorContainer
    }

    val cardModifier = if (item.onClick != null) {
        Modifier
            .fillMaxWidth()
            .clickable(onClick = item.onClick)
    } else {
        Modifier.fillMaxWidth()
    }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = cardModifier
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = LifeOsDimens.ListTileHorizontalPadding,
                vertical = LifeOsDimens.ListTileVerticalPadding
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = item.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = LifeOsGroupedShapes.VerticalMiddle,
                color = badgeBg
            ) {
                Text(
                    text = item.statusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = badgeFg,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
