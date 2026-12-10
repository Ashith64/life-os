package app.lifeos.collectors.usage

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UsageStatsReader @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun getDefaultLauncherPackage(): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return runCatching {
            context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
        }.getOrNull()
    }

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun queryDailyAppUsageCurbox(dayStartMs: Long, dayEndMs: Long): Map<String, Long> {
        if (!hasUsageAccess() || dayEndMs <= dayStartMs) return emptyMap()
        val usageStatsManager =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return emptyMap()

        val lookbackStart = (dayStartMs - CurboxActivityTimeline.MAX_OPEN_MS).coerceAtLeast(0L)
        val usageEvents = usageStatsManager.queryEvents(lookbackStart, dayEndMs) ?: return emptyMap()
        val timeline = CurboxActivityTimeline(CurboxActivityTimeline.ignoredPackages(context))
        val spansByPkg = HashMap<String, MutableList<Pair<Long, Long>>>()
        val reusableEvent = UsageEvents.Event()

        fun recordSpan(span: CurboxActivityTimeline.Span, rawEnd: Long) {
            val s = maxOf(span.start, dayStartMs)
            val e = minOf(rawEnd, dayEndMs)
            if (e > s) {
                spansByPkg.getOrPut(span.packageName) { mutableListOf() }.add(s to e)
            }
        }

        while (usageEvents.hasNextEvent()) {
            if (!usageEvents.getNextEvent(reusableEvent)) break
            timeline.process(reusableEvent, ::recordSpan)
        }
        timeline.closeAll(dayEndMs, lost = false, ::recordSpan)

        return spansByPkg.mapValues { (_, spans) ->
            CurboxActivityTimeline.mergeSpansAndSum(spans)
        }.filterValues { it > 0L }
    }

    fun queryEvents(startMs: Long, endMs: Long): List<RawUsageEvent> {
        if (!hasUsageAccess() || endMs <= startMs) {
            return emptyList()
        }

        val usageStatsManager =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return emptyList()

        val usageEvents = usageStatsManager.queryEvents(startMs, endMs) ?: return emptyList()
        val result = mutableListOf<RawUsageEvent>()
        val reusableEvent = UsageEvents.Event()

        while (usageEvents.hasNextEvent()) {
            if (!usageEvents.getNextEvent(reusableEvent)) break
            val mappedType = mapEventType(reusableEvent.eventType) ?: continue
            result.add(
                RawUsageEvent(
                    tsUtc = reusableEvent.timeStamp,
                    type = mappedType,
                    packageName = reusableEvent.packageName.orEmpty(),
                    className = reusableEvent.className
                )
            )
        }

        return result
    }

    private fun mapEventType(eventType: Int): UsageEventType? = when (eventType) {
        UsageEvents.Event.ACTIVITY_RESUMED -> UsageEventType.ACTIVITY_RESUMED
        UsageEvents.Event.ACTIVITY_PAUSED -> UsageEventType.ACTIVITY_PAUSED
        UsageEvents.Event.ACTIVITY_STOPPED -> UsageEventType.ACTIVITY_STOPPED
        UsageEvents.Event.SCREEN_INTERACTIVE -> UsageEventType.SCREEN_INTERACTIVE
        UsageEvents.Event.SCREEN_NON_INTERACTIVE -> UsageEventType.SCREEN_NON_INTERACTIVE
        UsageEvents.Event.KEYGUARD_SHOWN -> UsageEventType.KEYGUARD_SHOWN
        UsageEvents.Event.KEYGUARD_HIDDEN -> UsageEventType.KEYGUARD_HIDDEN
        UsageEvents.Event.DEVICE_SHUTDOWN -> UsageEventType.DEVICE_SHUTDOWN
        UsageEvents.Event.DEVICE_STARTUP -> UsageEventType.DEVICE_STARTUP
        else -> null
    }
}
