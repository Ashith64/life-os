package app.lifeos.spikea.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class SpikeLogFormatter(
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {

    private val dateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)

    private val timeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.US)

    fun formatForClipboard(
        dayLabel: String,
        report: DayUsageReport,
        comparison: DigitalWellbeingComparison? = null,
        filteredTimeline: List<AnnotatedUsageEvent> = report.timeline,
        activeTypeFilter: UsageEventType? = null,
        activePackageFilter: String = ""
    ): String {
        val totalFiltered = filteredTimeline.size
        val eventsToInclude = if (totalFiltered > MAX_CLIPBOARD_EVENTS) {
            filteredTimeline.takeLast(MAX_CLIPBOARD_EVENTS)
        } else {
            filteredTimeline
        }

        return formatReport(
            dayLabel = dayLabel,
            report = report,
            comparison = comparison,
            eventsToInclude = eventsToInclude,
            totalFilteredCount = totalFiltered,
            isClipboardCapped = totalFiltered > MAX_CLIPBOARD_EVENTS,
            activeTypeFilter = activeTypeFilter,
            activePackageFilter = activePackageFilter
        )
    }

    fun formatFullExport(
        dayLabel: String,
        report: DayUsageReport,
        comparison: DigitalWellbeingComparison? = null,
        filteredTimeline: List<AnnotatedUsageEvent> = report.timeline,
        activeTypeFilter: UsageEventType? = null,
        activePackageFilter: String = ""
    ): String {
        return formatReport(
            dayLabel = dayLabel,
            report = report,
            comparison = comparison,
            eventsToInclude = filteredTimeline,
            totalFilteredCount = filteredTimeline.size,
            isClipboardCapped = false,
            activeTypeFilter = activeTypeFilter,
            activePackageFilter = activePackageFilter
        )
    }

    private fun formatReport(
        dayLabel: String,
        report: DayUsageReport,
        comparison: DigitalWellbeingComparison?,
        eventsToInclude: List<AnnotatedUsageEvent>,
        totalFilteredCount: Int,
        isClipboardCapped: Boolean,
        activeTypeFilter: UsageEventType?,
        activePackageFilter: String
    ): String = buildString {
        appendLine("=== Life OS Spike A — Usage Report ===")
        appendLine("Day: $dayLabel")
        appendLine(
            "Window: ${formatDateTime(report.dayStartMs)} -> ${formatDateTime(report.dayEndMs)} (${zoneId.id})"
        )
        appendLine()

        appendLine("--- Summary ---")
        appendLine("Total Screen-On Time: ${formatDuration(report.totalScreenOnMs)}")
        appendLine("Total App-Foreground Time: ${formatDuration(report.totalAppForegroundMs)}")
        appendLine("Unlock Count (KEYGUARD_HIDDEN): ${report.unlockCount}")
        appendLine()

        appendLine("--- Event Type Counts ---")
        UsageEventType.entries.forEach { type ->
            val count = report.eventCounts[type] ?: 0
            appendLine("${type.displayName}: $count")
        }
        appendLine()

        if (comparison != null) {
            appendLine("--- Digital Wellbeing Comparison ---")
            appendLine(
                String.format(
                    Locale.US,
                    "Digital Wellbeing Input: %.1f min",
                    comparison.digitalWellbeingMinutes
                )
            )
            appendLine("Screen-On vs DW: ${formatDelta(comparison.screenOnDelta)}")
            appendLine("App-Foreground vs DW: ${formatDelta(comparison.appForegroundDelta)}")
            appendLine("Closer Metric: ${comparison.closerMetric.name}")
            appendLine()
        }

        appendLine("--- Per-App Foreground Totals (${report.perAppForeground.size}) ---")
        if (report.perAppForeground.isEmpty()) {
            appendLine("(none)")
        } else {
            report.perAppForeground.forEachIndexed { idx, app ->
                appendLine(
                    "${idx + 1}. ${app.appLabel} (${app.packageName}): ${formatDuration(app.durationMs)}"
                )
            }
        }
        appendLine()

        val filterSummary = buildString {
            append("type=${activeTypeFilter?.displayName ?: "ALL"}")
            if (activePackageFilter.isNotBlank()) {
                append(", package~=${activePackageFilter.trim()}")
            }
        }
        appendLine("--- Raw Event Timeline ($filterSummary) ---")
        if (isClipboardCapped) {
            appendLine(
                "[TRUNCATED FOR CLIPBOARD: showing latest ${eventsToInclude.size} of $totalFilteredCount filtered events; use Save .txt for full log]"
            )
        } else {
            appendLine("Showing ${eventsToInclude.size} of $totalFilteredCount filtered events")
        }

        if (eventsToInclude.isEmpty()) {
            appendLine("(no events)")
        } else {
            eventsToInclude.forEach { item ->
                val timeStr = formatTime(item.event.timestampMs)
                val target = if (!item.event.className.isNullOrBlank()) {
                    "${item.event.packageName}/${item.event.className}"
                } else {
                    item.event.packageName
                }
                val flags = buildList {
                    if (item.isForceClosed) {
                        val pkgs = item.forceClosedPackages.joinToString(",")
                        if (pkgs.isNotEmpty()) {
                            add("FORCE_CLOSED:$pkgs")
                        } else {
                            add("FORCE_CLOSED")
                        }
                    }
                    if (item.isIgnoredBetweenShutdownAndStartup) {
                        add("IGNORED_BETWEEN_SHUTDOWN_AND_STARTUP")
                    }
                }
                val flagSuffix = if (flags.isNotEmpty()) " [${flags.joinToString(" | ")}]" else ""
                appendLine("$timeStr | ${item.event.type.displayName} | $target$flagSuffix")
            }
        }
    }

    private fun formatDateTime(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).format(dateTimeFormatter)

    private fun formatTime(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).format(timeFormatter)

    private fun formatDuration(durationMs: Long): String {
        val totalSeconds = (durationMs.coerceAtLeast(0L)) / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        val totalMinutes = durationMs.coerceAtLeast(0L) / 60_000.0
        return String.format(
            Locale.US,
            "%dh %02dm %02ds (%.1f min)",
            hours,
            minutes,
            seconds,
            totalMinutes
        )
    }

    private fun formatDelta(delta: MetricDelta): String {
        val pct = delta.diffPercent?.let {
            String.format(Locale.US, "%+.1f%%", it)
        } ?: "N/A"
        return String.format(
            Locale.US,
            "measured=%.1f min, diff=%+.1f min (%s)",
            delta.measuredMinutes,
            delta.diffMinutes,
            pct
        )
    }

    companion object {
        const val MAX_CLIPBOARD_EVENTS = 200
    }
}
