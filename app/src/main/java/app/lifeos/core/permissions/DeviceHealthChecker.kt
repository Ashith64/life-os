package app.lifeos.core.permissions

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AppOpsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.content.ContextCompat

data class DeviceHealthStatus(
    val hasUsageAccess: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val hasActivityRecognition: Boolean = false,
    val hasPostNotifications: Boolean = false
)

object DeviceHealthChecker {

    fun check(context: Context): DeviceHealthStatus {
        val appContext = context.applicationContext
        return DeviceHealthStatus(
            hasUsageAccess = hasUsageAccess(appContext),
            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations(appContext),
            hasActivityRecognition = hasActivityRecognition(appContext),
            hasPostNotifications = hasPostNotifications(appContext)
        )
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
