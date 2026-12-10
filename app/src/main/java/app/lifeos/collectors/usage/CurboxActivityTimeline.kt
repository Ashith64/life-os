package app.lifeos.collectors.usage

import android.app.usage.UsageEvents
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.lang.reflect.Method

/**
 * Digital Wellbeing-compatible activity span tracker adapted from Curbox (`ActivityTimeline`).
 *
 * Counts each activity from `ACTIVITY_RESUMED` to `ACTIVITY_STOPPED` (ignoring `ACTIVITY_PAUSED`
 * and `SCREEN_NON_INTERACTIVE`), uses `getInstanceId()` + `getTaskRootPackageName()` when
 * available, caps lost/stale spans at 30s, and merges overlapping spans per package.
 */
class CurboxActivityTimeline(private val ignoredPackages: Set<String>) {

    class Span(val packageName: String, val start: Long)

    private val open = HashMap<Any, Span>()

    fun process(event: UsageEvents.Event, onClosed: (Span, Long) -> Unit) {
        val packageName = event.packageName ?: return
        val timestamp = event.timeStamp
        when (event.eventType) {
            UsageEvents.Event.ACTIVITY_RESUMED -> {
                val owner = taskRootPackage(event) ?: packageName
                if (owner in ignoredPackages) return
                val key = activityKey(event, packageName)
                if (key in open) return
                open[key] = Span(owner, timestamp)
            }

            UsageEvents.Event.ACTIVITY_STOPPED -> {
                val span = open.remove(activityKey(event, packageName)) ?: return
                onClosed(span, countedEnd(span, timestamp, lost = false))
            }

            UsageEvents.Event.DEVICE_SHUTDOWN -> {
                closeAll(timestamp, lost = true, onClosed)
            }
        }
    }

    fun closeAll(at: Long, lost: Boolean = false, onClosed: (Span, Long) -> Unit) {
        val spans = open.values.toList()
        open.clear()
        for (span in spans) {
            onClosed(span, countedEnd(span, at, lost))
        }
    }

    private fun countedEnd(span: Span, at: Long, lost: Boolean): Long =
        if (lost || at - span.start > MAX_OPEN_MS) {
            minOf(at, span.start + LOST_ACTIVITY_MS)
        } else {
            at
        }

    companion object {
        private const val LOST_ACTIVITY_MS = 30_000L
        const val MAX_OPEN_MS = 3L * 60L * 60L * 1_000L
        private val IGNORED_PACKAGES = setOf(
            "com.android.systemui",
            "com.samsung.android.app.aodservice"
        )

        fun ignoredPackages(context: Context): Set<String> {
            val launcher = runCatching {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                    ?.activityInfo?.packageName
            }.getOrNull()
            return buildSet {
                addAll(IGNORED_PACKAGES)
                add(context.packageName)
                if (!launcher.isNullOrBlank()) add(launcher)
            }
        }

        fun mergeSpansAndSum(spans: List<Pair<Long, Long>>): Long {
            if (spans.isEmpty()) return 0L
            val sorted = spans.sortedBy { it.first }
            var total = 0L
            var curStart = sorted[0].first
            var curEnd = sorted[0].second
            for (i in 1 until sorted.size) {
                val (s, e) = sorted[i]
                if (s <= curEnd) {
                    if (e > curEnd) curEnd = e
                } else {
                    total += (curEnd - curStart).coerceAtLeast(0L)
                    curStart = s
                    curEnd = e
                }
            }
            total += (curEnd - curStart).coerceAtLeast(0L)
            return total
        }

        private val getInstanceId: Method? by lazy { hiddenEventMethod("getInstanceId") }
        private val getTaskRootPackageName: Method? by lazy { hiddenEventMethod("getTaskRootPackageName") }

        private fun hiddenEventMethod(name: String): Method? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
            return runCatching { UsageEvents.Event::class.java.getMethod(name) }.getOrNull()
        }

        private fun taskRootPackage(event: UsageEvents.Event): String? =
            runCatching { getTaskRootPackageName?.invoke(event) as? String }.getOrNull()

        private fun activityKey(event: UsageEvents.Event, packageName: String): Any {
            val instanceId = runCatching { getInstanceId?.invoke(event) as? Int }.getOrNull()
            return if (instanceId != null && instanceId != 0) instanceId else packageName to event.className
        }
    }
}
