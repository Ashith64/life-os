package app.lifeos.core.rollups

import app.lifeos.collectors.steps.StepsCollector
import app.lifeos.collectors.steps.StepsPayload
import app.lifeos.collectors.usage.AppSessionPayload
import app.lifeos.collectors.usage.ScreenEventPayload
import app.lifeos.collectors.usage.UsageCollectorEngine
import app.lifeos.collectors.usage.UsageEventType
import app.lifeos.core.checkins.CheckInPayload
import app.lifeos.core.checkins.CheckInRepository
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.tasks.TaskStatus
import kotlinx.serialization.json.encodeToJsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class DailyRollupEngineTest {

    private val json = EventEnvelope.DefaultJson
    private val localDate = "2026-12-09"
    private val computedAt = Instant.parse("2026-12-09T18:00:00Z").toEpochMilli()

    @Test
    fun compute_aggregatesScreenAppsUnlocksTasksAndCheckIns() {
        val t0 = Instant.parse("2026-12-09T06:00:00Z").toEpochMilli()
        val t1 = t0 + 10 * 60_000L // +10m
        val t2 = t0 + 30 * 60_000L // +30m
        val t3 = t0 + 45 * 60_000L // +45m

        val events = listOf(
            // Screen-on interval 1: 10m (closed by SCREEN_NON_INTERACTIVE)
            screenEvent("s1", t0, UsageEventType.SCREEN_INTERACTIVE),
            screenEvent("s2", t0 + 1_000L, UsageEventType.KEYGUARD_HIDDEN),
            screenEvent("s3", t1, UsageEventType.SCREEN_NON_INTERACTIVE),
            // Screen-on interval 2: 15m (closed by DEVICE_SHUTDOWN)
            screenEvent("s4", t2, UsageEventType.SCREEN_INTERACTIVE),
            screenEvent("s5", t2 + 1_000L, UsageEventType.KEYGUARD_HIDDEN),
            screenEvent("s6", t3, UsageEventType.DEVICE_SHUTDOWN),

            // App sessions: alpha = 12m (2 sessions), beta = 12m (1 session), gamma = 20m (1 session)
            appSessionEvent("a1", t0, "com.example.alpha", 5 * 60_000L),
            appSessionEvent("a2", t2, "com.example.alpha", 7 * 60_000L),
            appSessionEvent("a3", t0 + 5 * 60_000L, "com.example.beta", 12 * 60_000L),
            appSessionEvent("a4", t2 + 1_000L, "com.example.gamma", 20 * 60_000L),

            // Check-ins: mood avg = (4+2)/2 = 3.0, energy avg = (5+3)/2 = 4.0, stress avg = 2.0
            checkInEvent("c1", t0, mood = 4, energy = 5, stress = 2),
            checkInEvent("c2", t2, mood = 2, energy = 3, stress = null)
        )

        val tasks = listOf(
            task(1L, TaskStatus.DONE),
            task(2L, TaskStatus.DONE),
            task(3L, TaskStatus.DONE_LATE),
            task(4L, TaskStatus.MISSED),
            task(5L, TaskStatus.OPEN)
        )

        val rollup = DailyRollupEngine.compute(
            localDate = localDate,
            events = events,
            tasks = tasks,
            computedAtUtc = computedAt
        )

        assertEquals(EventEnvelope.CURRENT_SCHEMA_VERSION, rollup.schemaVersion)
        assertEquals(DailyRollupMetrics.CURRENT_ROLLUP_VERSION, rollup.rollupVersion)
        assertEquals(localDate, rollup.localDate)
        assertEquals(computedAt, rollup.computedAtUtc)

        // Screen metrics: 10m + 15m = 25m
        assertEquals(25 * 60_000L, rollup.totalScreenOnMs)
        assertEquals(2, rollup.screenOnCount)
        assertEquals(2, rollup.unlockCount)

        // App foreground: 5 + 7 + 12 + 20 = 44m
        assertEquals(44 * 60_000L, rollup.totalAppForegroundMs)
        assertEquals(3, rollup.topApps.size)
        // Sorted by durationMs desc, then sessionCount desc, then packageName asc
        assertEquals("com.example.gamma", rollup.topApps[0].packageName)
        assertEquals(20 * 60_000L, rollup.topApps[0].durationMs)
        assertEquals("com.example.alpha", rollup.topApps[1].packageName)
        assertEquals(12 * 60_000L, rollup.topApps[1].durationMs)
        assertEquals(2, rollup.topApps[1].sessionCount)
        assertEquals("com.example.beta", rollup.topApps[2].packageName)
        assertEquals(12 * 60_000L, rollup.topApps[2].durationMs)
        assertEquals(1, rollup.topApps[2].sessionCount)

        // Tasks
        assertEquals(2, rollup.tasksDone)
        assertEquals(1, rollup.tasksDoneLate)
        assertEquals(1, rollup.tasksMissed)
        assertEquals(1, rollup.tasksOpen)

        // Check-ins
        assertEquals(2, rollup.checkInCount)
        assertEquals(3.0, rollup.avgMood!!, 0.0001)
        assertEquals(4.0, rollup.avgEnergy!!, 0.0001)
        assertEquals(2.0, rollup.avgStress!!, 0.0001)
    }

    @Test
    fun compute_aggregatesSteps() {
        val t0 = Instant.parse("2026-12-09T08:00:00Z").toEpochMilli()

        val events = listOf(
            // Step deltas: 450 + 1200 = 1650
            stepsEvent("st1", t0 + 100_000L, deltaSteps = 450, sensorTotal = 10_450L),
            stepsEvent("st2", t0 + 200_000L, deltaSteps = 1_200, sensorTotal = 11_650L)
        )

        val rollup = DailyRollupEngine.compute(
            localDate = localDate,
            events = events,
            tasks = emptyList(),
            computedAtUtc = computedAt
        )

        assertEquals(3, rollup.rollupVersion)
        assertEquals(1_650, rollup.stepCount)
    }

    @Test
    fun compute_prefersHealthConnectStepTotalOverPeriodicWorkerFallback() {
        val t0 = Instant.parse("2026-12-09T06:00:00Z").toEpochMilli()
        val rollup = DailyRollupEngine.compute(
            localDate = localDate,
            events = listOf(
                stepsEvent("hc1", t0, deltaSteps = 2_400, sensorTotal = 2_400L, source = "health_connect"),
                stepsEvent("hc2", t0 + 3_600_000L, deltaSteps = 1_560, sensorTotal = 3_960L, source = "health_connect"),
                stepsEvent("pw1", t0 + 4_200_000L, deltaSteps = 5_145, sensorTotal = 24_177L, source = "periodic_worker")
            ),
            tasks = emptyList(),
            computedAtUtc = computedAt
        )

        assertEquals(3_960, rollup.stepCount)
    }

    @Test
    fun decodeV2RollupJson_defaultsPhase7FieldsCleanly() {
        val legacyV2Json = """
            {
              "schema_version": 1,
              "rollup_version": 2,
              "local_date": "2026-12-08",
              "computed_at_utc": 1765200000000,
              "total_screen_on_ms": 3600000,
              "total_app_foreground_ms": 3000000,
              "unlock_count": 15,
              "screen_on_count": 20,
              "top_apps": [],
              "tasks_done": 3,
              "tasks_done_late": 0,
              "tasks_missed": 1,
              "tasks_open": 0,
              "checkin_count": 1,
              "avg_mood": 4.0,
              "sleep_duration_ms": 27000000,
              "sleep_verified": true
            }
        """.trimIndent()

        val decoded = json.decodeFromString<DailyRollupMetrics>(legacyV2Json)

        assertEquals(2, decoded.rollupVersion)
        assertEquals("2026-12-08", decoded.localDate)
        assertEquals(3_600_000L, decoded.totalScreenOnMs)
        assertEquals(15, decoded.unlockCount)
        assertEquals(27_000_000L, decoded.sleepDurationMs)
        assertEquals(true, decoded.sleepVerified)

        // New v3 fields default cleanly
        assertEquals(0, decoded.stepCount)
    }

    @Test
    fun compute_emptyDayReturnsCleanDefaults() {
        val rollup = DailyRollupEngine.compute(
            localDate = localDate,
            events = emptyList(),
            tasks = emptyList(),
            computedAtUtc = computedAt
        )

        assertEquals(0L, rollup.totalScreenOnMs)
        assertEquals(0L, rollup.totalAppForegroundMs)
        assertEquals(0, rollup.unlockCount)
        assertEquals(0, rollup.screenOnCount)
        assertTrue(rollup.topApps.isEmpty())
        assertEquals(0, rollup.tasksDone)
        assertEquals(0, rollup.tasksDoneLate)
        assertEquals(0, rollup.tasksMissed)
        assertEquals(0, rollup.tasksOpen)
        assertEquals(0, rollup.checkInCount)
        assertNull(rollup.avgMood)
        assertNull(rollup.avgEnergy)
        assertNull(rollup.avgStress)
        assertEquals(0, rollup.stepCount)
    }

    private fun screenEvent(id: String, tsUtc: Long, type: UsageEventType): EventEnvelope =
        EventEnvelope(
            id = id,
            tsUtc = tsUtc,
            tzOffsetMin = 330,
            localDate = localDate,
            stream = EventStreams.SCREEN,
            type = type.name,
            payload = json.encodeToJsonElement(ScreenEventPayload("android")),
            source = UsageCollectorEngine.SOURCE_USAGE_STATS,
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = "0.1.0-alpha01"
        )

    private fun appSessionEvent(
        id: String,
        tsUtc: Long,
        packageName: String,
        durationMs: Long
    ): EventEnvelope = EventEnvelope(
        id = id,
        tsUtc = tsUtc,
        tzOffsetMin = 330,
        localDate = localDate,
        stream = EventStreams.APP_SESSION,
        type = UsageCollectorEngine.TYPE_APP_SESSION,
        payload = json.encodeToJsonElement(
            AppSessionPayload(
                packageName = packageName,
                startTs = tsUtc,
                endTs = tsUtc + durationMs,
                durationMs = durationMs,
                closeReason = "ACTIVITY_PAUSED"
            )
        ),
        source = UsageCollectorEngine.SOURCE_USAGE_STATS,
        schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
        appVersion = "0.1.0-alpha01"
    )

    private fun checkInEvent(
        id: String,
        tsUtc: Long,
        mood: Int?,
        energy: Int?,
        stress: Int?
    ): EventEnvelope = EventEnvelope(
        id = id,
        tsUtc = tsUtc,
        tzOffsetMin = 330,
        localDate = localDate,
        stream = EventStreams.CHECKIN,
        type = CheckInRepository.TYPE_STATE_CHECKIN,
        payload = json.encodeToJsonElement(
            CheckInPayload(mood = mood, energy = energy, stress = stress)
        ),
        source = CheckInRepository.SOURCE_USER,
        schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
        appVersion = "0.1.0-alpha01"
    )

    private fun stepsEvent(
        id: String,
        tsUtc: Long,
        deltaSteps: Int,
        sensorTotal: Long,
        source: String = "periodic_worker"
    ): EventEnvelope = EventEnvelope(
        id = id,
        tsUtc = tsUtc,
        tzOffsetMin = 330,
        localDate = localDate,
        stream = EventStreams.STEPS,
        type = StepsCollector.TYPE_STEPS_DELTA,
        payload = json.encodeToJsonElement(
            StepsPayload(
                deltaSteps = deltaSteps,
                sensorTotal = sensorTotal
            )
        ),
        source = source,
        schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
        appVersion = "0.1.0-alpha01"
    )

    private fun task(id: Long, status: String): TaskInstanceEntity = TaskInstanceEntity(
        id = id,
        date = localDate,
        title = "Task $id",
        status = status,
        originDate = localDate
    )
}
