package app.lifeos.features.sleep

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.lifeos.MainActivity
import app.lifeos.R
import app.lifeos.core.db.dao.SleepNightDao
import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.prefs.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SleepWakeupNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: UserPreferencesRepository,
    private val sleepNightDao: SleepNightDao
) {
    private val mutex = Mutex()

    suspend fun maybeNotifyForWakeup(
        todayDate: String,
        nowUtcMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean = mutex.withLock {
        val prefs = preferencesRepository.preferences.first()
        val night = sleepNightDao.getPrimaryNightForDate(todayDate)
        val localHour = Instant.ofEpochMilli(nowUtcMs).atZone(zoneId).hour

        val allowed = SleepWakeupGate.shouldNotifyWakeup(
            sleepEnabled = prefs.sleepEnabled,
            wakeupReminderEnabled = prefs.sleepWakeupReminderEnabled,
            todayDate = todayDate,
            night = night,
            lastNotifiedDate = prefs.lastSleepWakeupPromptDate,
            nowUtcMs = nowUtcMs,
            localHour = localHour,
            cutoffHour = prefs.dayCutoffHour
        )
        if (!allowed || night == null) return@withLock false

        val posted = postNotification(night, zoneId)
        if (posted) {
            preferencesRepository.recordSleepWakeupPromptDate(todayDate)
        }
        posted
    }

    fun cancelNotification() {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }

    private fun postNotification(night: SleepNightEntity, zoneId: ZoneId): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Wake-up Sleep Check",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Automatic morning prompt to confirm bedtime, wake time, and sleep quality."
        }
        manager?.createNotificationChannel(channel)

        val bedFormatted = Instant.ofEpochMilli(night.bedTs)
            .atZone(zoneId)
            .format(AMPM_TIME_FORMATTER)
        val wakeFormatted = Instant.ofEpochMilli(night.wakeTs)
            .atZone(zoneId)
            .format(AMPM_TIME_FORMATTER)
        val durationLabel = formatDuration((night.wakeTs - night.bedTs).coerceAtLeast(0L))

        val openSleepIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_EDIT_SLEEP_DATE, night.nightDate)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN,
            openSleepIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.life_os_logo)
            .setContentTitle("Good morning • Slept $durationLabel")
            .setContentText("$bedFormatted – $wakeFormatted • Tap to confirm & rate quality")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .addAction(0, "Confirm & Rate", pendingIntent)
            .setAutoCancel(true)
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    private fun formatDuration(durationMs: Long): String {
        val totalMinutes = durationMs / 60_000L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours > 0L) "${hours}h ${minutes}m" else "${minutes}m"
    }

    companion object {
        const val CHANNEL_ID = "lifeos_sleep_wakeup"
        const val NOTIFICATION_ID = 4101
        const val EXTRA_EDIT_SLEEP_DATE = "extra_sleep_confirm_date"

        private const val REQUEST_CODE_OPEN = 4103
        private val AMPM_TIME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    }
}
