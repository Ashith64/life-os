package app.lifeos.sync

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.lifeos.MainActivity
import app.lifeos.core.permissions.DeviceHealthChecker
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts and clears notifications when background Google Drive backups fail or require
 * re-authorization, deep-linking straight to the Drive Backup screen.
 *
 * Privacy invariant: never include personal data, filenames, or access tokens in notifications.
 */
@Singleton
class DriveSyncNotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun ensureChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Drive Backup Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Alerts when automatic Google Drive backups fail or need reconnection."
        }
        manager.createNotificationChannel(channel)
    }

    @SuppressLint("MissingPermission")
    fun showBackupFailureNotification(reason: String): Boolean {
        if (!DeviceHealthChecker.hasPostNotifications(context)) {
            return false
        }
        ensureChannel()

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_DRIVE_BACKUP, true)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN_DRIVE_BACKUP,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val safeBody = reason.ifBlank {
            "Automatic Google Drive backup needs attention. Tap to review."
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Google Drive backup needs attention")
            .setContentText(safeBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(safeBody))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(
            NOTIFICATION_ID_DRIVE_BACKUP_FAILURE,
            notification
        )
        return true
    }

    fun cancelBackupFailureNotification() {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_DRIVE_BACKUP_FAILURE)
    }

    companion object {
        const val CHANNEL_ID = "drive_backup_alerts"
        const val NOTIFICATION_ID_DRIVE_BACKUP_FAILURE = 5101
        const val EXTRA_OPEN_DRIVE_BACKUP = "extra_open_drive_backup"

        private const val REQUEST_CODE_OPEN_DRIVE_BACKUP = 5102
    }
}
