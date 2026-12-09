package app.lifeos.spikea.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZoneOffset

class SpikeLogFormatterTest {

    private lateinit var formatter: SpikeLogFormatter

    private val dayStart = 1_700_000_000_000L
    private val dayEnd = dayStart + 24 * 60 * 60_000L

    @Before
    fun setUp() {
        formatter = SpikeLogFormatter(zoneId = ZoneOffset.UTC)
    }

    @Test
    fun formatForClipboard_capsAtLatest200EventsAndAddsTruncationNotice() {
        val timeline = (1..250).map { i ->
            AnnotatedUsageEvent(
                id = "evt_$i",
                event = RawUsageEvent(
                    timestampMs = dayStart + i * 1_000L,
                    type = UsageEventType.ACTIVITY_RESUMED,
                    packageName = "com.app.pkg$i",
                    className = "Activity$i"
                )
            )
        }

        val report = sampleReport(timeline)
        val output = formatter.formatForClipboard(
            dayLabel = "Yesterday",
            report = report
        )

        assertTrue(output.contains("[TRUNCATED FOR CLIPBOARD: showing latest 200 of 250 filtered events"))
        assertFalse(output.contains("com.app.pkg1/Activity1"))
        assertFalse(output.contains("com.app.pkg50/Activity50"))
        assertTrue(output.contains("com.app.pkg51/Activity51"))
        assertTrue(output.contains("com.app.pkg250/Activity250"))
    }

    @Test
    fun formatFullExport_includesAll250EventsWithoutTruncationNotice() {
        val timeline = (1..250).map { i ->
            AnnotatedUsageEvent(
                id = "evt_$i",
                event = RawUsageEvent(
                    timestampMs = dayStart + i * 1_000L,
                    type = UsageEventType.ACTIVITY_RESUMED,
                    packageName = "com.app.pkg$i",
                    className = "Activity$i"
                )
            )
        }

        val report = sampleReport(timeline)
        val output = formatter.formatFullExport(
            dayLabel = "Yesterday",
            report = report
        )

        assertFalse(output.contains("TRUNCATED FOR CLIPBOARD"))
        assertTrue(output.contains("Showing 250 of 250 filtered events"))
        assertTrue(output.contains("com.app.pkg1/Activity1"))
        assertTrue(output.contains("com.app.pkg50/Activity50"))
        assertTrue(output.contains("com.app.pkg250/Activity250"))
    }

    @Test
    fun formatForClipboard_includesSummaryComparisonPerAppAndFlags() {
        val timeline = listOf(
            AnnotatedUsageEvent(
                id = "1",
                event = RawUsageEvent(
                    timestampMs = dayStart + 60_000L,
                    type = UsageEventType.SCREEN_NON_INTERACTIVE,
                    packageName = "android"
                ),
                isForceClosed = true,
                forceClosedPackages = listOf("com.youtube")
            ),
            AnnotatedUsageEvent(
                id = "2",
                event = RawUsageEvent(
                    timestampMs = dayStart + 120_000L,
                    type = UsageEventType.ACTIVITY_RESUMED,
                    packageName = "com.ghost",
                    className = "Main"
                ),
                isIgnoredBetweenShutdownAndStartup = true
            )
        )

        val report = sampleReport(timeline)
        val comparison = UsageEventAnalyzer().compareWithDigitalWellbeing(
            digitalWellbeingMinutes = 100.0,
            screenOnMs = report.totalScreenOnMs,
            appForegroundMs = report.totalAppForegroundMs
        )

        val output = formatter.formatForClipboard(
            dayLabel = "Today",
            report = report,
            comparison = comparison,
            filteredTimeline = timeline,
            activeTypeFilter = null,
            activePackageFilter = ""
        )

        assertFalse(output.contains("TRUNCATED FOR CLIPBOARD"))
        assertTrue(output.contains("Total Screen-On Time:"))
        assertTrue(output.contains("Total App-Foreground Time:"))
        assertTrue(output.contains("Unlock Count (KEYGUARD_HIDDEN): 5"))
        assertTrue(output.contains("Digital Wellbeing Input: 100.0 min"))
        assertTrue(output.contains("Closer Metric: APP_FOREGROUND"))
        assertTrue(output.contains("1. YouTube (com.youtube):"))
        assertTrue(output.contains("[FORCE_CLOSED:com.youtube]"))
        assertTrue(output.contains("[IGNORED_BETWEEN_SHUTDOWN_AND_STARTUP]"))
    }

    private fun sampleReport(timeline: List<AnnotatedUsageEvent>): DayUsageReport {
        return DayUsageReport(
            dayStartMs = dayStart,
            dayEndMs = dayEnd,
            totalScreenOnMs = 115 * 60_000L,
            totalAppForegroundMs = 98 * 60_000L,
            unlockCount = 5,
            eventCounts = UsageEventType.entries.associateWith { 1 },
            perAppForeground = listOf(
                AppForegroundTotal(
                    packageName = "com.youtube",
                    appLabel = "YouTube",
                    durationMs = 98 * 60_000L
                )
            ),
            timeline = timeline
        )
    }
}
