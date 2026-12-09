package app.lifeos.spikea.data

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import app.lifeos.spikea.domain.RawUsageEvent
import app.lifeos.spikea.domain.UsageEventType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

enum class DaySelection(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday")
}

data class UsageFetchResult(
    val daySelection: DaySelection,
    val dayStartMs: Long,
    val dayEndMs: Long,
    val queryStartMs: Long,
    val events: List<RawUsageEvent>,
    val appLabels: Map<String, String>
)

class UsageEventsDataSource(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() },
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return when (mode) {
            AppOpsManager.MODE_ALLOWED -> true
            AppOpsManager.MODE_DEFAULT -> {
                context.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) ==
                    PackageManager.PERMISSION_GRANTED
            }
            else -> false
        }
    }

    suspend fun fetchEvents(daySelection: DaySelection): UsageFetchResult = withContext(ioDispatcher) {
        val zoneId = zoneIdProvider()
        val nowMs = nowProvider()
        val todayLocalDate = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()

        val (dayStartMs, dayEndMs) = when (daySelection) {
            DaySelection.TODAY -> {
                val start = todayLocalDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
                start to maxOf(start, nowMs)
            }
            DaySelection.YESTERDAY -> {
                val yesterday = todayLocalDate.minusDays(1)
                val start = yesterday.atStartOfDay(zoneId).toInstant().toEpochMilli()
                val end = todayLocalDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
                start to end
            }
        }

        // Query 6 hours before the selected day starts to seed open session state across midnight.
        val queryStartMs = (dayStartMs - LOOKBACK_MS).coerceAtLeast(0L)

        val usageStatsManager =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        val rawEvents = mutableListOf<RawUsageEvent>()
        val packagesSeen = mutableSetOf<String>()

        if (usageStatsManager != null && dayEndMs > queryStartMs) {
            val usageEvents = usageStatsManager.queryEvents(queryStartMs, dayEndMs)
            val eventHolder = UsageEvents.Event()
            while (usageEvents != null && usageEvents.hasNextEvent()) {
                usageEvents.getNextEvent(eventHolder)
                val mappedType = mapEventType(eventHolder.eventType) ?: continue
                val pkg = eventHolder.packageName ?: UNKNOWN_PACKAGE
                packagesSeen.add(pkg)
                rawEvents.add(
                    RawUsageEvent(
                        timestampMs = eventHolder.timeStamp,
                        type = mappedType,
                        packageName = pkg,
                        className = eventHolder.className
                    )
                )
            }
        }

        val labels = resolveAppLabels(packagesSeen)

        UsageFetchResult(
            daySelection = daySelection,
            dayStartMs = dayStartMs,
            dayEndMs = dayEndMs,
            queryStartMs = queryStartMs,
            events = rawEvents,
            appLabels = labels
        )
    }

    private fun resolveAppLabels(packages: Set<String>): Map<String, String> {
        val pm = context.packageManager
        val flags = PackageManager.ApplicationInfoFlags.of(0L)
        return buildMap(packages.size) {
            for (pkg in packages) {
                val label = try {
                    val info = pm.getApplicationInfo(pkg, flags)
                    pm.getApplicationLabel(info).toString().ifBlank { pkg }
                } catch (_: PackageManager.NameNotFoundException) {
                    pkg
                } catch (_: SecurityException) {
                    pkg
                }
                put(pkg, label)
            }
        }
    }

    private fun mapEventType(eventType: Int): UsageEventType? = when (eventType) {
        UsageEvents.Event.SCREEN_INTERACTIVE -> UsageEventType.SCREEN_INTERACTIVE
        UsageEvents.Event.SCREEN_NON_INTERACTIVE -> UsageEventType.SCREEN_NON_INTERACTIVE
        UsageEvents.Event.KEYGUARD_SHOWN -> UsageEventType.KEYGUARD_SHOWN
        UsageEvents.Event.KEYGUARD_HIDDEN -> UsageEventType.KEYGUARD_HIDDEN
        UsageEvents.Event.ACTIVITY_RESUMED -> UsageEventType.ACTIVITY_RESUMED
        UsageEvents.Event.ACTIVITY_PAUSED -> UsageEventType.ACTIVITY_PAUSED
        UsageEvents.Event.ACTIVITY_STOPPED -> UsageEventType.ACTIVITY_STOPPED
        UsageEvents.Event.DEVICE_SHUTDOWN -> UsageEventType.DEVICE_SHUTDOWN
        UsageEvents.Event.DEVICE_STARTUP -> UsageEventType.DEVICE_STARTUP
        else -> null
    }

    companion object {
        val LOOKBACK_MS: Long = TimeUnit.HOURS.toMillis(6)
        private const val UNKNOWN_PACKAGE = "unknown"
    }
}
