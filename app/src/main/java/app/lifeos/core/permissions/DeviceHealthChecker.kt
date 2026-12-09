package app.lifeos.core.permissions

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AppOpsManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.Uri
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.lifeos.collectors.web.WebAccessibilityService
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.model.EventEnvelope
import app.lifeos.security.EncryptionMeta
import java.io.File
import java.nio.charset.StandardCharsets

data class DeviceHealthStatus(
    val hasUsageAccess: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val hasActivityRecognition: Boolean = false,
    val hasPostNotifications: Boolean = false,
    val isAccessibilityServiceEnabled: Boolean = false,
    val isNotificationListenerEnabled: Boolean = false,
    val hasStepCounterSensor: Boolean = false,
    val isEncryptionEnabled: Boolean = false
)

object DeviceHealthChecker {

    fun check(context: Context): DeviceHealthStatus {
        val appContext = context.applicationContext
        return DeviceHealthStatus(
            hasUsageAccess = hasUsageAccess(appContext),
            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations(appContext),
            hasActivityRecognition = hasActivityRecognition(appContext),
            hasPostNotifications = hasPostNotifications(appContext),
            isAccessibilityServiceEnabled = isAccessibilityServiceEnabled(appContext),
            isNotificationListenerEnabled = isNotificationListenerEnabled(appContext),
            hasStepCounterSensor = hasStepCounterSensor(appContext),
            isEncryptionEnabled = isEncryptionEnabled(appContext)
        )
    }

    fun isEncryptionEnabled(context: Context): Boolean {
        val metaDir = File(
            File(context.filesDir, DayMirrorRegenerator.ROOT_DIR_NAME),
            EncryptionMeta.META_DIR_NAME
        )
        val metaFile = File(metaDir, EncryptionMeta.FILE_ENCRYPTION_META)
        val dekFile = File(metaDir, EncryptionMeta.FILE_DEK_KEYSET)
        if (!metaFile.exists() || !dekFile.exists()) return false
        val meta = runCatching {
            EventEnvelope.DefaultJson.decodeFromString<EncryptionMeta>(
                metaFile.readText(StandardCharsets.UTF_8)
            )
        }.getOrNull() ?: return false
        return meta.migrationState == EncryptionMeta.STATE_ENCRYPTED
    }

    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return false
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun hasActivityRecognition(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACTIVITY_RECOGNITION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasPostNotifications(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val accessibilityEnabled = runCatching {
            Settings.Secure.getInt(
                context.contentResolver,
                Settings.Secure.ACCESSIBILITY_ENABLED,
                0
            )
        }.getOrDefault(0)
        if (accessibilityEnabled != 1) return false

        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        if (enabledServices.isBlank()) return false

        val expectedComponent = ComponentName(context, WebAccessibilityService::class.java)
        val fullName = expectedComponent.flattenToString()
        val shortName = expectedComponent.flattenToShortString()

        return enabledServices
            .split(':')
            .any { entry ->
                entry.equals(fullName, ignoreCase = true) ||
                    entry.equals(shortName, ignoreCase = true)
            }
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        return NotificationManagerCompat
            .getEnabledListenerPackages(context)
            .contains(context.packageName)
    }

    fun hasStepCounterSensor(context: Context): Boolean {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return false
        return sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
    }

    fun buildUsageAccessIntent(context: Context): Intent {
        val targeted = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        return if (targeted.resolveActivity(context.packageManager) != null) {
            targeted
        } else {
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        }
    }

    @SuppressLint("BatteryLife")
    fun buildBatteryOptimizationIntent(context: Context): Intent {
        val directRequest = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        )
        return if (directRequest.resolveActivity(context.packageManager) != null) {
            directRequest
        } else {
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }
    }

    fun openUsageAccessSettings(context: Context) {
        val primary = buildUsageAccessIntent(context)
        val fallback = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        launchSafely(context, primary, fallback)
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val primary = buildBatteryOptimizationIntent(context)
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        val appDetailsFallback = buildAppDetailsIntent(context)
        launchSafely(context, primary, fallback, appDetailsFallback)
    }

    fun openAccessibilitySettings(context: Context) {
        launchSafely(
            context,
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            buildAppDetailsIntent(context)
        )
    }

    fun openNotificationListenerSettings(context: Context) {
        launchSafely(
            context,
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
            buildAppDetailsIntent(context)
        )
    }

    fun openAppDetailsSettings(context: Context) {
        launchSafely(context, buildAppDetailsIntent(context))
    }

    private fun buildAppDetailsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )

    private fun launchSafely(context: Context, vararg intents: Intent) {
        for (intent in intents) {
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Try next fallback intent
            } catch (_: SecurityException) {
                // Try next fallback intent
            }
        }
    }
}
