package app.lifeos.collectors.usage

import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import kotlinx.serialization.json.decodeFromJsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class UsageCollectorEngineTest {

    // IST = UTC+05:30 = +330 min
    private val istOffsetMin: (Long) -> Int = { 330 }
    private val json = EventEnvelope.DefaultJson
    private val appVersion = "0.1.0-alpha01"

    @Test
    fun deduplicatesRawEventsAndProducesDeterministicIds() {
        val t1 = Instant.parse("2026-12-09T06:00:00Z").toEpochMilli()
        val t2 = Instant.parse("2026-12-09T06:05:00Z").toEpochMilli()

        val raw = listOf(
            RawUsageEvent(t1, UsageEventType.SCREEN_INTERACTIVE, "android"),
            RawUsageEvent(t1, UsageEventType.SCREEN_INTERACTIVE, "android"), // duplicate
            RawUsageEvent(t1, UsageEventType.KEYGUARD_HIDDEN, "android"),
            RawUsageEvent(t1, UsageEventType.ACTIVITY_RESUMED, "com.example.reader"),
            RawUsageEvent(t1, UsageEventType.ACTIVITY_RESUMED, "com.example.reader"), // duplicate
            RawUsageEvent(t2, UsageEventType.ACTIVITY_PAUSED, "com.example.reader")
        )

        val run1 = UsageCollectorEngine.process(
            rawEvents = raw,
            previousState = OpenSessionState(),
            tzOffsetMinProvider = istOffsetMin,
            cutoffHour = 4,
            appVersion = appVersion
        )
        val run2 = UsageCollectorEngine.process(
            rawEvents = raw.shuffled(),
            previousState = OpenSessionState(),
            tzOffsetMinProvider = istOffsetMin,
            cutoffHour = 4,
            appVersion = appVersion
        )

        assertEquals(2, run1.screenEvents.size)
        assertEquals(1, run1.appSessionEvents.size)
        assertEquals(run1.screenEvents.map { it.id }, run2.screenEvents.map { it.id })
        assertEquals(run1.appSessionEvents.map { it.id }, run2.appSessionEvents.map { it.id })

        val payload = json.decodeFromJsonElement<AppSessionPayload>(run1.appSessionEvents[0].payload)
        assertEquals("com.example.reader", payload.packageName)
        assertEquals(300_000L, payload.durationMs)
        assertEquals("ACTIVITY_PAUSED", payload.closeReason)
    }

    @Test
    fun watermarkContinuationAndOpenSessionPersistedAcrossRuns() {
        val t1 = Instant.parse("2026-12-09T07:00:00Z").toEpochMilli()
        val t2 = Instant.parse("2026-12-09T07:10:00Z").toEpochMilli()
        val t3 = Instant.parse("2026-12-09T07:25:00Z").toEpochMilli()

        // Run 1: app opens at t1 and stays open past the watermark (t2)
        val firstBatch = listOf(
            RawUsageEvent(t1, UsageEventType.SCREEN_INTERACTIVE, "android"),
            RawUsageEvent(t1, UsageEventType.ACTIVITY_RESUMED, "com.example.notes")
        )
        val out1 = UsageCollectorEngine.process(
            rawEvents = firstBatch,
            previousState = OpenSessionState(),
            tzOffsetMinProvider = istOffsetMin,
            cutoffHour = 4,
            appVersion = appVersion
        )

        assertTrue(out1.appSessionEvents.isEmpty())
        assertEquals("com.example.notes", out1.nextState.openAppPackage)
        assertEquals(t1, out1.nextState.openAppStartTs)
        assertEquals(t1, out1.nextState.lastProcessedTs)

        // Run 2: includes overlapping t1 events plus pause at t3
        val secondBatch = listOf(
            RawUsageEvent(t1, UsageEventType.SCREEN_INTERACTIVE, "android"),
            RawUsageEvent(t1, UsageEventType.ACTIVITY_RESUMED, "com.example.notes"),
            RawUsageEvent(t2, UsageEventType.KEYGUARD_HIDDEN, "android"),
            RawUsageEvent(t3, UsageEventType.ACTIVITY_PAUSED, "com.example.notes")
        )
        val out2 = UsageCollectorEngine.process(
            rawEvents = secondBatch,
            previousState = out1.nextState,
            tzOffsetMinProvider = istOffsetMin,
            cutoffHour = 4,
            appVersion = appVersion
        )

        // Overlapping t1 events were skipped; only t2 KEYGUARD_HIDDEN emitted as screen event
        assertEquals(1, out2.screenEvents.size)
        assertEquals(UsageEventType.KEYGUARD_HIDDEN.name, out2.screenEvents[0].type)

        // App session closed cleanly across runs with full 25m duration
        assertEquals(1, out2.appSessionEvents.size)
        val session = json.decodeFromJsonElement<AppSessionPayload>(out2.appSessionEvents[0].payload)
        assertEquals("com.example.notes", session.packageName)
        assertEquals(t1, session.startTs)
        assertEquals(t3, session.endTs)
        assertEquals(25 * 60_000L, session.durationMs)
        assertNull(out2.nextState.openAppPackage)
        assertNull(out2.nextState.openAppStartTs)
        assertTrue(out2.nextState.activeAppClasses.isEmpty())
        assertEquals(t3, out2.nextState.lastProcessedTs)
    }

    @Test
    fun keepsSessionOpenAcrossMultiActivityTransitionsWithinSamePackage() {
        val t1 = Instant.parse("2026-12-09T08:00:00Z").toEpochMilli()
        val t2 = Instant.parse("2026-12-09T08:02:00Z").toEpochMilli()
        val t3 = Instant.parse("2026-12-09T08:02:01Z").toEpochMilli()
        val t4 = Instant.parse("2026-12-09T08:02:02Z").toEpochMilli()
        val t5 = Instant.parse("2026-12-09T08:10:00Z").toEpochMilli()

        val pkg = "com.example.browser"
        val activityA = "com.example.browser.MainActivity"
        val activityB = "com.example.browser.SettingsActivity"

        // Split across two runs to also verify activeAppClasses persistence across watermarks
        val run1 = UsageCollectorEngine.process(
            rawEvents = listOf(
                RawUsageEvent(t1, UsageEventType.ACTIVITY_RESUMED, pkg, className = activityA),
                RawUsageEvent(t2, UsageEventType.ACTIVITY_RESUMED, pkg, className = activityB),
                RawUsageEvent(t3, UsageEventType.ACTIVITY_PAUSED, pkg, className = activityA),
                RawUsageEvent(t4, UsageEventType.ACTIVITY_STOPPED, pkg, className = activityA)
            ),
            previousState = OpenSessionState(),
            tzOffsetMinProvider = istOffsetMin,
            cutoffHour = 4,
            appVersion = appVersion
        )

        // Session must remain open because activityB is still active
        assertTrue(run1.appSessionEvents.isEmpty())
        assertEquals(pkg, run1.nextState.openAppPackage)
        assertEquals(t1, run1.nextState.openAppStartTs)
        assertEquals(setOf(activityB), run1.nextState.activeAppClasses)

        val run2 = UsageCollectorEngine.process(
            rawEvents = listOf(
                RawUsageEvent(t5, UsageEventType.ACTIVITY_PAUSED, pkg, className = activityB)
            ),
            previousState = run1.nextState,
            tzOffsetMinProvider = istOffsetMin,
            cutoffHour = 4,
            appVersion = appVersion
        )

        assertEquals(1, run2.appSessionEvents.size)
        val session = json.decodeFromJsonElement<AppSessionPayload>(run2.appSessionEvents[0].payload)
        assertEquals(pkg, session.packageName)
        assertEquals(t1, session.startTs)
        assertEquals(t5, session.endTs)
        assertEquals(10 * 60_000L, session.durationMs)
        assertEquals(UsageEventType.ACTIVITY_PAUSED.name, session.closeReason)
        assertNull(run2.nextState.openAppPackage)
        assertNull(run2.nextState.openAppStartTs)
        assertTrue(run2.nextState.activeAppClasses.isEmpty())
    }

    @Test
    fun splitsSessionCrossingLogicalDayCutoff0400() {
        // 2026-12-09 03:45:00 IST == 2026-12-08T22:15:00Z (logical date 2026-12-08)
        // 2026-12-09 04:00:00 IST == 2026-12-08T22:30:00Z (cutoff boundary -> 2026-12-09)
        // 2026-12-09 04:20:00 IST == 2026-12-08T22:50:00Z (logical date 2026-12-09)
        val startTs = Instant.parse("2026-12-08T22:15:00Z").toEpochMilli()
        val boundaryTs = Instant.parse("2026-12-08T22:30:00Z").toEpochMilli()
        val endTs = Instant.parse("2026-12-08T22:50:00Z").toEpochMilli()

        val output = UsageCollectorEngine.process(
            rawEvents = listOf(
                RawUsageEvent(startTs, UsageEventType.ACTIVITY_RESUMED, "com.example.video"),
                RawUsageEvent(endTs, UsageEventType.ACTIVITY_STOPPED, "com.example.video")
            ),
            previousState = OpenSessionState(),
            tzOffsetMinProvider = istOffsetMin,
            cutoffHour = 4,
            appVersion = appVersion
        )

        assertEquals(2, output.appSessionEvents.size)
        assertEquals(setOf("2026-12-08", "2026-12-09"), output.affectedLocalDates)

        val seg1 = output.appSessionEvents[0]
        val seg1Payload = json.decodeFromJsonElement<AppSessionPayload>(seg1.payload)
        assertEquals("2026-12-08", seg1.localDate)
        assertEquals(startTs, seg1Payload.startTs)
        assertEquals(boundaryTs, seg1Payload.endTs)
        assertEquals(15 * 60_000L, seg1Payload.durationMs)

        val seg2 = output.appSessionEvents[1]
        val seg2Payload = json.decodeFromJsonElement<AppSessionPayload>(seg2.payload)
        assertEquals("2026-12-09", seg2.localDate)
        assertEquals(boundaryTs, seg2Payload.startTs)
        assertEquals(endTs, seg2Payload.endTs)
        assertEquals(20 * 60_000L, seg2Payload.durationMs)
    }

    @Test
    fun closesOpenSessionOnScreenNonInteractive() {
        val t1 = Instant.parse("2026-12-09T09:00:00Z").toEpochMilli()
        val t2 = Instant.parse("2026-12-09T09:04:00Z").toEpochMilli()

        val output = UsageCollectorEngine.process(
            rawEvents = listOf(
                RawUsageEvent(t1, UsageEventType.SCREEN_INTERACTIVE, "android"),
                RawUsageEvent(
                    t1,
                    UsageEventType.ACTIVITY_RESUMED,
                    "com.example.chat",
                    className = "com.example.chat.ChatActivity"
                ),
                RawUsageEvent(t2, UsageEventType.SCREEN_NON_INTERACTIVE, "android")
            ),
            previousState = OpenSessionState(),
            tzOffsetMinProvider = istOffsetMin,
            cutoffHour = 4,
            appVersion = appVersion
        )

        assertEquals(1, output.appSessionEvents.size)
        val session = json.decodeFromJsonElement<AppSessionPayload>(output.appSessionEvents[0].payload)
        assertEquals("com.example.chat", session.packageName)
        assertEquals(4 * 60_000L, session.durationMs)
        assertEquals(UsageEventType.SCREEN_NON_INTERACTIVE.name, session.closeReason)
        assertFalse(output.nextState.isScreenInteractive)
        assertNull(output.nextState.openAppPackage)
        assertTrue(output.nextState.activeAppClasses.isEmpty())
    }

    @Test
    fun closesSessionOnShutdownAndIgnoresOpenEventsUntilStartup() {
        val t1 = Instant.parse("2026-12-09T10:00:00Z").toEpochMilli()
        val tShutdown = Instant.parse("2026-12-09T10:03:00Z").toEpochMilli()
        val tPhantomScreen = Instant.parse("2026-12-09T10:03:30Z").toEpochMilli()
        val tPhantomResume = Instant.parse("2026-12-09T10:04:00Z").toEpochMilli()
        val tStartup = Instant.parse("2026-12-09T10:10:00Z").toEpochMilli()
        val tResumeAfter = Instant.parse("2026-12-09T10:11:00Z").toEpochMilli()
        val tPauseAfter = Instant.parse("2026-12-09T10:16:00Z").toEpochMilli()

        // First verify SCREEN_INTERACTIVE while powered off keeps isScreenInteractive = false
        val whileOff = UsageCollectorEngine.process(
            rawEvents = listOf(
                RawUsageEvent(
                    t1,
                    UsageEventType.ACTIVITY_RESUMED,
                    "com.example.before",
                    className = "com.example.before.MainActivity"
                ),
                RawUsageEvent(tShutdown, UsageEventType.DEVICE_SHUTDOWN, "android"),
                RawUsageEvent(tPhantomScreen, UsageEventType.SCREEN_INTERACTIVE, "android"),
                RawUsageEvent(
                    tPhantomResume,
                    UsageEventType.ACTIVITY_RESUMED,
                    "com.example.phantom",
                    className = "com.example.phantom.MainActivity"
                )
            ),
            previousState = OpenSessionState(),
            tzOffsetMinProvider = istOffsetMin,
            cutoffHour = 4,
            appVersion = appVersion
        )

        assertTrue(whileOff.nextState.isPoweredOff)
        assertFalse(whileOff.nextState.isScreenInteractive)
        assertNull(whileOff.nextState.openAppPackage)
        assertTrue(whileOff.nextState.activeAppClasses.isEmpty())
        assertEquals(
            listOf(UsageEventType.DEVICE_SHUTDOWN.name, UsageEventType.SCREEN_INTERACTIVE.name),
            whileOff.screenEvents.map { it.type }
        )

        val afterBoot = UsageCollectorEngine.process(
            rawEvents = listOf(
                RawUsageEvent(tStartup, UsageEventType.DEVICE_STARTUP, "android"),
                RawUsageEvent(
                    tResumeAfter,
                    UsageEventType.ACTIVITY_RESUMED,
                    "com.example.after",
                    className = "com.example.after.MainActivity"
                ),
                RawUsageEvent(
                    tPauseAfter,
                    UsageEventType.ACTIVITY_PAUSED,
                    "com.example.after",
                    className = "com.example.after.MainActivity"
                )
            ),
            previousState = whileOff.nextState,
            tzOffsetMinProvider = istOffsetMin,
            cutoffHour = 4,
            appVersion = appVersion
        )

        assertEquals(
            listOf(UsageEventType.DEVICE_STARTUP.name),
            afterBoot.screenEvents.map { it.type }
        )

        // Only "before" (closed by DEVICE_SHUTDOWN) and "after" exist; "phantom" was ignored.
        assertEquals(1, whileOff.appSessionEvents.size)
        val first = json.decodeFromJsonElement<AppSessionPayload>(whileOff.appSessionEvents[0].payload)
        assertEquals("com.example.before", first.packageName)
        assertEquals(3 * 60_000L, first.durationMs)
        assertEquals(UsageEventType.DEVICE_SHUTDOWN.name, first.closeReason)

        assertEquals(1, afterBoot.appSessionEvents.size)
        val second = json.decodeFromJsonElement<AppSessionPayload>(afterBoot.appSessionEvents[0].payload)
        assertEquals("com.example.after", second.packageName)
        assertEquals(5 * 60_000L, second.durationMs)
        assertEquals(UsageEventType.ACTIVITY_PAUSED.name, second.closeReason)
        assertFalse(afterBoot.nextState.isPoweredOff)
        assertFalse(afterBoot.nextState.isScreenInteractive)
        assertTrue(afterBoot.nextState.activeAppClasses.isEmpty())
    }

    @Test
    fun emitsUnlockKeyguardHiddenEventsInScreenStream() {
        val t1 = Instant.parse("2026-12-09T11:00:00Z").toEpochMilli()
        val t2 = Instant.parse("2026-12-09T11:01:00Z").toEpochMilli()

        val output = UsageCollectorEngine.process(
            rawEvents = listOf(
                RawUsageEvent(t1, UsageEventType.KEYGUARD_SHOWN, "android"),
                RawUsageEvent(t2, UsageEventType.KEYGUARD_HIDDEN, "android")
            ),
            previousState = OpenSessionState(),
            tzOffsetMinProvider = istOffsetMin,
            cutoffHour = 4,
            appVersion = appVersion
        )

        assertEquals(2, output.screenEvents.size)
        assertTrue(output.screenEvents.all { it.stream == EventStreams.SCREEN })
        assertEquals(UsageEventType.KEYGUARD_SHOWN.name, output.screenEvents[0].type)
        assertEquals(UsageEventType.KEYGUARD_HIDDEN.name, output.screenEvents[1].type)
    }

    @Test
    fun excludedLauncherClosesPreviousSession_andCheckpointFlushesWithoutDoubleCounting() {
        val t1 = Instant.parse("2026-12-09T12:00:00Z").toEpochMilli()
        val tLauncher = Instant.parse("2026-12-09T12:05:00Z").toEpochMilli()
        val tYoutube = Instant.parse("2026-12-09T12:06:00Z").toEpochMilli()
        val tCheckpoint = Instant.parse("2026-12-09T12:10:00Z").toEpochMilli()
        val tPause = Instant.parse("2026-12-09T12:13:00Z").toEpochMilli()

        val firstRun = UsageCollectorEngine.process(
            rawEvents = listOf(
                RawUsageEvent(t1, UsageEventType.ACTIVITY_RESUMED, "com.example.chat"),
                RawUsageEvent(tLauncher, UsageEventType.ACTIVITY_RESUMED, "com.sec.android.app.launcher"),
                RawUsageEvent(tYoutube, UsageEventType.ACTIVITY_RESUMED, "com.google.android.youtube")
            ),
            previousState = OpenSessionState(),
            tzOffsetMinProvider = istOffsetMin,
            cutoffHour = 0,
            appVersion = appVersion,
            excludedPackages = setOf("com.sec.android.app.launcher"),
            checkpointTs = tCheckpoint
        )

        assertEquals(2, firstRun.appSessionEvents.size)
        val chat = json.decodeFromJsonElement<AppSessionPayload>(firstRun.appSessionEvents[0].payload)
        assertEquals("com.example.chat", chat.packageName)
        assertEquals(5 * 60_000L, chat.durationMs)

        val ytPart1 = json.decodeFromJsonElement<AppSessionPayload>(firstRun.appSessionEvents[1].payload)
        assertEquals("com.google.android.youtube", ytPart1.packageName)
        assertEquals(4 * 60_000L, ytPart1.durationMs)
        assertEquals(UsageCollectorEngine.CLOSE_REASON_CHECKPOINT, ytPart1.closeReason)
        assertEquals("com.google.android.youtube", firstRun.nextState.openAppPackage)
        assertEquals(tCheckpoint, firstRun.nextState.openAppStartTs)

        val secondRun = UsageCollectorEngine.process(
            rawEvents = listOf(
                RawUsageEvent(tPause, UsageEventType.ACTIVITY_PAUSED, "com.google.android.youtube")
            ),
            previousState = firstRun.nextState,
            tzOffsetMinProvider = istOffsetMin,
            cutoffHour = 0,
            appVersion = appVersion,
            excludedPackages = setOf("com.sec.android.app.launcher"),
            checkpointTs = tPause + 60_000L
        )

        assertEquals(1, secondRun.appSessionEvents.size)
        val ytPart2 = json.decodeFromJsonElement<AppSessionPayload>(secondRun.appSessionEvents[0].payload)
        assertEquals(3 * 60_000L, ytPart2.durationMs)
        assertNull(secondRun.nextState.openAppPackage)
    }
}
