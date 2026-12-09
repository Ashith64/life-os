package app.lifeos.ui.settings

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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var healthStatus by remember(context) {
        mutableStateOf(DeviceHealthChecker.check(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                healthStatus = DeviceHealthChecker.check(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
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
            description = "Enables passive Sleep API segment and classification events.",
            statusLabel = "PHASE 4",
            isReady = false,
            isStub = true
        ),
        HealthCheckItem(
            id = "accessibility_url",
            title = "Accessibility URL Reader",
            description = "Best-effort browser URL bar reading for Chrome and Samsung Internet.",
            statusLabel = "PHASE 7",
            isReady = false,
            isStub = true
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
