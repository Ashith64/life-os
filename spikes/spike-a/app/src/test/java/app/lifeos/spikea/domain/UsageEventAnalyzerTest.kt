package app.lifeos.spikea.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UsageEventAnalyzerTest {

    private lateinit var analyzer: UsageEventAnalyzer

    private val dayStart = 1_700_000_000_000L
    private val min = 60_000L
    private val hour = 60 * min
    private val dayEnd = dayStart + 24 * hour

    @Before
    fun setUp() {
        analyzer = UsageEventAnalyzer()
    }

    @Test
    fun normalSessions_computesScreenOnAppTotalsUnlocksAndEventCounts() {
        val events = listOf(
            RawUsageEvent(dayStart + 10 * min, UsageEventType.SCREEN_INTERACTIVE, "android"),
            RawUsageEvent(dayStart + 10 * min + 1_000L, UsageEventType.KEYGUARD_HIDDEN, "android"),
            RawUsageEvent(dayStart + 11 * min, UsageEventType.ACTIVITY_RESUMED, "com.youtube", "Main"),
            RawUsageEvent(dayStart + 31 * min, UsageEventType.ACTIVITY_PAUSED, "com.youtube", "Main"),
            RawUsageEvent(dayStart + 32 * min, UsageEventType.ACTIVITY_RESUMED, "com.chrome", "Tabs"),
            RawUsageEvent(dayStart + 42 * min, UsageEventType.ACTIVITY_STOPPED, "com.chrome", "Tabs"),
            RawUsageEvent(dayStart + 45 * min, UsageEventType.KEYGUARD_SHOWN, "android"),
            RawUsageEvent(dayStart + 45 * min, UsageEventType.SCREEN_NON_INTERACTIVE, "android")
        )

        val report = analyzer.analyze(
            events = events,
            dayStartMs = dayStart,
            dayEndMs = dayEnd,
            appLabels = mapOf("com.youtube" to "YouTube", "com.chrome" to "Chrome")
        )

        assertEquals(35 * min, report.totalScreenOnMs)
        assertEquals(30 * min, report.totalAppForegroundMs)
        assertEquals(1, report.unlockCount)
        assertEquals(2, report.perAppForeground.size)
        assertEquals("com.youtube", report.perAppForeground[0].packageName)
        assertEquals("YouTube", report.perAppForeground[0].appLabel)
        assertEquals(20 * min, report.perAppForeground[0].durationMs)
        assertEquals("com.chrome", report.perAppForeground[1].packageName)
        assertEquals(10 * min, report.perAppForeground[1].durationMs)

        assertEquals(1, report.eventCounts[UsageEventType.SCREEN_INTERACTIVE])
        assertEquals(1, report.eventCounts[UsageEventType.SCREEN_NON_INTERACTIVE])
        assertEquals(1, report.eventCounts[UsageEventType.KEYGUARD_SHOWN])
        assertEquals(1, report.eventCounts[UsageEventType.KEYGUARD_HIDDEN])
        assertEquals(2, report.eventCounts[UsageEventType.ACTIVITY_RESUMED])
        assertEquals(1, report.eventCounts[UsageEventType.ACTIVITY_PAUSED])
        assertEquals(1, report.eventCounts[UsageEventType.ACTIVITY_STOPPED])
        assertEquals(0, report.eventCounts[UsageEventType.DEVICE_SHUTDOWN])
        assertEquals(0, report.eventCounts[UsageEventType.DEVICE_STARTUP])
        assertTrue(report.timeline.none { it.isForceClosed })
    }

    @Test
    fun screenOffWithoutActivityPaused_forceClosesOpenAppSession() {
        val events = listOf(
            RawUsageEvent(dayStart + 1 * hour, UsageEventType.SCREEN_INTERACTIVE, "android"),
            RawUsageEvent(dayStart + 1 * hour, UsageEventType.ACTIVITY_RESUMED, "com.reddit", "Feed"),
            RawUsageEvent(dayStart + 1 * hour + 15 * min, UsageEventType.SCREEN_NON_INTERACTIVE, "android")
        )

        val report = analyzer.analyze(events, dayStart, dayEnd)

        assertEquals(15 * min, report.totalScreenOnMs)
        assertEquals(15 * min, report.totalAppForegroundMs)
        assertEquals(1, report.perAppForeground.size)
        assertEquals(15 * min, report.perAppForeground[0].durationMs)

        val screenOffItem = report.timeline.last()
        assertEquals(UsageEventType.SCREEN_NON_INTERACTIVE, screenOffItem.event.type)
        assertTrue(screenOffItem.isForceClosed)
        assertEquals(listOf("com.reddit"), screenOffItem.forceClosedPackages)
    }

    @Test
    fun deviceShutdown_forceClosesOpenScreenAndAppSessions() {
        val events = listOf(
            RawUsageEvent(dayStart + 2 * hour, UsageEventType.SCREEN_INTERACTIVE, "android"),
            RawUsageEvent(dayStart + 2 * hour + 2 * min, UsageEventType.ACTIVITY_RESUMED, "com.notes", "Edit"),
            RawUsageEvent(dayStart + 2 * hour + 12 * min, UsageEventType.DEVICE_SHUTDOWN, "android")
        )

        val report = analyzer.analyze(events, dayStart, dayEnd)

        assertEquals(12 * min, report.totalScreenOnMs)
        assertEquals(10 * min, report.totalAppForegroundMs)

        val shutdownItem = report.timeline.last()
        assertEquals(UsageEventType.DEVICE_SHUTDOWN, shutdownItem.event.type)
        assertTrue(shutdownItem.isForceClosed)
        assertEquals(listOf("com.notes"), shutdownItem.forceClosedPackages)
    }

    @Test
    fun openEventsBetweenShutdownAndStartup_areIgnoredAndMarked() {
        val events = listOf(
            RawUsageEvent(dayStart + 1 * hour, UsageEventType.DEVICE_SHUTDOWN, "android"),
            RawUsageEvent(dayStart + 2 * hour, UsageEventType.SCREEN_INTERACTIVE, "android"),
            RawUsageEvent(dayStart + 2 * hour + 1 * min, UsageEventType.ACTIVITY_RESUMED, "com.ghost", "Main"),
            RawUsageEvent(dayStart + 5 * hour, UsageEventType.DEVICE_STARTUP, "android"),
            RawUsageEvent(dayStart + 5 * hour + 1 * min, UsageEventType.SCREEN_INTERACTIVE, "android"),
            RawUsageEvent(dayStart + 5 * hour + 11 * min, UsageEventType.SCREEN_NON_INTERACTIVE, "android")
        )

        val report = analyzer.analyze(events, dayStart, dayEnd)

        assertEquals(10 * min, report.totalScreenOnMs)
        assertEquals(0L, report.totalAppForegroundMs)
        assertTrue(report.perAppForeground.isEmpty())

        val ignoredEvents = report.timeline.filter { it.isIgnoredBetweenShutdownAndStartup }
        assertEquals(2, ignoredEvents.size)
        assertEquals(UsageEventType.SCREEN_INTERACTIVE, ignoredEvents[0].event.type)
        assertEquals(UsageEventType.ACTIVITY_RESUMED, ignoredEvents[1].event.type)
    }

    @Test
    fun sessionStartingBeforeMidnightAndEndingAfter_seedsStateAndClampsToSelectedDay() {
        // 6-hour lookback window contains events before dayStart.
        val events = listOf(
            RawUsageEvent(dayStart - 3 * hour, UsageEventType.SCREEN_INTERACTIVE, "android"),
            RawUsageEvent(dayStart - 3 * hour, UsageEventType.KEYGUARD_HIDDEN, "android"),
            RawUsageEvent(dayStart - 2 * hour, UsageEventType.ACTIVITY_RESUMED, "com.reader", "Book"),
            // Session crosses midnight and closes 25 minutes into the selected day.
            RawUsageEvent(dayStart + 25 * min, UsageEventType.ACTIVITY_PAUSED, "com.reader", "Book"),
            RawUsageEvent(dayStart + 30 * min, UsageEventType.SCREEN_NON_INTERACTIVE, "android")
        )

        val report = analyzer.analyze(events, dayStart, dayEnd)

        // Only the portion within [dayStart, dayEnd] is counted.
        assertEquals(30 * min, report.totalScreenOnMs)
        assertEquals(25 * min, report.totalAppForegroundMs)
        assertEquals(1, report.perAppForeground.size)
        assertEquals("com.reader", report.perAppForeground[0].packageName)
        assertEquals(25 * min, report.perAppForeground[0].durationMs)

        // Lookback events must not inflate today's unlock count, event counts, or timeline.
        assertEquals(0, report.unlockCount)
        assertEquals(0, report.eventCounts[UsageEventType.SCREEN_INTERACTIVE])
        assertEquals(0, report.eventCounts[UsageEventType.ACTIVITY_RESUMED])
        assertEquals(1, report.eventCounts[UsageEventType.ACTIVITY_PAUSED])
        assertEquals(1, report.eventCounts[UsageEventType.SCREEN_NON_INTERACTIVE])
        assertEquals(2, report.timeline.size)
    }

    @Test
    fun openSessionAtDayEnd_clampsToDayEndWithoutForceClose() {
        val events = listOf(
            RawUsageEvent(dayEnd - 20 * min, UsageEventType.SCREEN_INTERACTIVE, "android"),
            RawUsageEvent(dayEnd - 15 * min, UsageEventType.ACTIVITY_RESUMED, "com.chat", "Thread")
        )

        val report = analyzer.analyze(events, dayStart, dayEnd)

        assertEquals(20 * min, report.totalScreenOnMs)
        assertEquals(15 * min, report.totalAppForegroundMs)
        assertTrue(report.timeline.none { it.isForceClosed })
    }

    @Test
    fun compareWithDigitalWellbeing_computesDeltasAndHighlightsCloserMetric() {
        // DW = 100 min; Screen-On = 112 min (+12 min, +12%); App-FG = 97 min (-3 min, -3%)
        val comparison = analyzer.compareWithDigitalWellbeing(
            digitalWellbeingMinutes = 100.0,
            screenOnMs = 112 * min,
            appForegroundMs = 97 * min
        )

        assertNotNull(comparison)
        comparison!!
        assertEquals(12.0, comparison.screenOnDelta.diffMinutes, 0.001)
        assertEquals(12.0, comparison.screenOnDelta.diffPercent!!, 0.001)
        assertEquals(-3.0, comparison.appForegroundDelta.diffMinutes, 0.001)
        assertEquals(-3.0, comparison.appForegroundDelta.diffPercent!!, 0.001)
        assertEquals(CloserMetric.APP_FOREGROUND, comparison.closerMetric)
    }

    @Test
    fun compareWithDigitalWellbeing_handlesZeroEqualAndInvalidInputs() {
        assertNull(analyzer.compareWithDigitalWellbeing(null, 60 * min, 60 * min))
        assertNull(analyzer.compareWithDigitalWellbeing(-5.0, 60 * min, 60 * min))
        assertNull(analyzer.compareWithDigitalWellbeing(Double.NaN, 60 * min, 60 * min))
        assertNull(analyzer.compareWithDigitalWellbeing(Double.POSITIVE_INFINITY, 60 * min, 60 * min))

        // Digital Wellbeing = 0 with non-zero measured totals -> null percent (no divide-by-zero)
        val zeroDwNonZeroMeasured = analyzer.compareWithDigitalWellbeing(
            digitalWellbeingMinutes = 0.0,
            screenOnMs = 10 * min,
            appForegroundMs = 5 * min
        )
        assertNotNull(zeroDwNonZeroMeasured)
        assertNull(zeroDwNonZeroMeasured!!.screenOnDelta.diffPercent)
        assertNull(zeroDwNonZeroMeasured.appForegroundDelta.diffPercent)
        assertEquals(CloserMetric.APP_FOREGROUND, zeroDwNonZeroMeasured.closerMetric)

        // Both metrics equal distance -> CloserMetric.EQUAL
        val equalCase = analyzer.compareWithDigitalWellbeing(
            digitalWellbeingMinutes = 50.0,
            screenOnMs = 60 * min,
            appForegroundMs = 40 * min
        )
        assertNotNull(equalCase)
        assertEquals(CloserMetric.EQUAL, equalCase!!.closerMetric)

        // All zeros -> 0.0% diff, EQUAL
        val allZero = analyzer.compareWithDigitalWellbeing(0.0, 0L, 0L)
        assertNotNull(allZero)
        assertEquals(0.0, allZero!!.screenOnDelta.diffPercent!!, 0.001)
        assertEquals(CloserMetric.EQUAL, allZero.closerMetric)
    }

    @Test
    fun samePackageActivityTransition_doesNotPrematurelyCloseSession() {
        val events = listOf(
            RawUsageEvent(dayStart + 10 * min, UsageEventType.ACTIVITY_RESUMED, "com.app", "MainActivity"),
            RawUsageEvent(dayStart + 15 * min, UsageEventType.ACTIVITY_RESUMED, "com.app", "DetailActivity"),
            RawUsageEvent(dayStart + 16 * min, UsageEventType.ACTIVITY_PAUSED, "com.app", "MainActivity"),
            RawUsageEvent(dayStart + 25 * min, UsageEventType.ACTIVITY_PAUSED, "com.app", "DetailActivity")
        )

        val report = analyzer.analyze(events, dayStart, dayEnd)

        assertEquals(15 * min, report.totalAppForegroundMs)
        assertEquals(1, report.perAppForeground.size)
        assertEquals(15 * min, report.perAppForeground[0].durationMs)
        assertFalse(report.timeline.any { it.isForceClosed })
    }
}
