package app.lifeos.core.rollups

import app.lifeos.collectors.steps.StepsPayload
import app.lifeos.collectors.usage.AppSessionPayload
import app.lifeos.collectors.usage.UsageEventType
import app.lifeos.core.checkins.CheckInPayload
import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.db.entity.TaskInstanceEntity
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.tasks.TaskStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement

/**
 * Pure Kotlin aggregator producing [DailyRollupMetrics] for a single logical day
 * from raw events, task instances, and sleep nights.
 */
object DailyRollupEngine {

    private val json: Json = EventEnvelope.DefaultJson

    private data class AppAccumulator(
        var durationMs: Long = 0L,
        var sessionCount: Int = 0
    )

    fun compute(
        localDate: String,
        events: List<EventEnvelope>,
        tasks: List<TaskInstanceEntity>,
        computedAtUtc: Long,
        sleepNights: List<SleepNightEntity> = emptyList()
    ): DailyRollupMetrics {
        // 1. Screen events
        val screenEvents = events
            .filter { it.stream == EventStreams.SCREEN }
            .sortedWith(compareBy<EventEnvelope>({ it.tsUtc }, { it.id }))

        var totalScreenOnMs = 0L
        var screenOnStartTs: Long? = null
        var screenOnCount = 0
        var unlockCount = 0

        for (event in screenEvents) {
            when (event.type) {
                UsageEventType.SCREEN_INTERACTIVE.name -> {
                    screenOnCount++
                    if (screenOnStartTs == null) screenOnStartTs = event.tsUtc
                }

                UsageEventType.SCREEN_NON_INTERACTIVE.name,
                UsageEventType.DEVICE_SHUTDOWN.name -> {
                    val start = screenOnStartTs
                    if (start != null) {
                        totalScreenOnMs += (event.tsUtc - start).coerceAtLeast(0L)
                        screenOnStartTs = null
                    }
                }

                UsageEventType.KEYGUARD_HIDDEN.name -> unlockCount++
            }
        }

        // 2. App sessions
        val appTotals = mutableMapOf<String, AppAccumulator>()
        var totalAppForegroundMs = 0L

        for (event in events) {
            if (event.stream != EventStreams.APP_SESSION) continue
            val payload = runCatching {
                json.decodeFromJsonElement<AppSessionPayload>(event.payload)
            }.getOrNull() ?: continue

            val duration = payload.durationMs.coerceAtLeast(0L)
            if (payload.packageName.isBlank() || duration == 0L) continue

            totalAppForegroundMs += duration
            val acc = appTotals.getOrPut(payload.packageName) { AppAccumulator() }
            acc.durationMs += duration
            acc.sessionCount += 1
        }

        val topApps = appTotals.entries
            .map { (pkg, acc) ->
                AppUsageSummary(pkg, acc.durationMs, acc.sessionCount)
            }
            .sortedWith(
                compareByDescending<AppUsageSummary> { it.durationMs }
                    .thenByDescending { it.sessionCount }
                    .thenBy { it.packageName }
            )

        // 3. Tasks breakdown
        var tasksDone = 0
        var tasksDoneLate = 0
        var tasksMissed = 0
        var tasksOpen = 0

        for (task in tasks) {
            when (task.status) {
                TaskStatus.DONE -> tasksDone++
                TaskStatus.DONE_LATE -> tasksDoneLate++
                TaskStatus.MISSED -> tasksMissed++
                TaskStatus.OPEN -> tasksOpen++
            }
        }

        // 4. Check-ins and Steps
        val moods = mutableListOf<Int>()
        val energies = mutableListOf<Int>()
        val stresses = mutableListOf<Int>()
        var checkInCount = 0
        var hardwareStepDeltaSum = 0
        var healthConnectStepTotal: Int? = null

        for (event in events) {
            when (event.stream) {
                EventStreams.CHECKIN -> {
                    val payload = runCatching {
                        json.decodeFromJsonElement<CheckInPayload>(event.payload)
                    }.getOrNull() ?: continue
                    checkInCount++
                    payload.mood?.let { moods.add(it) }
                    payload.energy?.let { energies.add(it) }
                    payload.stress?.let { stresses.add(it) }
                }

                EventStreams.STEPS -> {
                    val payload = runCatching {
                        json.decodeFromJsonElement<StepsPayload>(event.payload)
                    }.getOrNull() ?: continue
                    if (event.source == SOURCE_HEALTH_CONNECT) {
                        val total = payload.sensorTotal.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                        healthConnectStepTotal = maxOf(healthConnectStepTotal ?: 0, total)
                    } else {
                        hardwareStepDeltaSum += payload.deltaSteps.coerceAtLeast(0)
                    }
                }
            }
        }

        // Health Connect provides the authoritative daily total from the system/Samsung Health;
        // only fall back to hardware step deltas when no Health Connect sample exists for the day.
        val stepCount = healthConnectStepTotal ?: hardwareStepDeltaSum

        // 5. Primary sleep night (nap == false)
        val primarySleep = sleepNights.firstOrNull { !it.nap }
        val sleepDurationMs = primarySleep?.let { (it.wakeTs - it.bedTs).coerceAtLeast(0L) }

        return DailyRollupMetrics(
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            rollupVersion = DailyRollupMetrics.CURRENT_ROLLUP_VERSION,
            localDate = localDate,
            computedAtUtc = computedAtUtc,
            totalScreenOnMs = totalScreenOnMs,
            totalAppForegroundMs = totalAppForegroundMs,
            unlockCount = unlockCount,
            screenOnCount = screenOnCount,
            topApps = topApps,
            tasksDone = tasksDone,
            tasksDoneLate = tasksDoneLate,
            tasksMissed = tasksMissed,
            tasksOpen = tasksOpen,
            checkInCount = checkInCount,
            avgMood = moods.takeIf { it.isNotEmpty() }?.average(),
            avgEnergy = energies.takeIf { it.isNotEmpty() }?.average(),
            avgStress = stresses.takeIf { it.isNotEmpty() }?.average(),
            sleepBedTs = primarySleep?.bedTs,
            sleepWakeTs = primarySleep?.wakeTs,
            sleepDurationMs = sleepDurationMs,
            sleepConfidence = primarySleep?.confidence,
            sleepVerified = primarySleep?.verified,
            sleepQuality = primarySleep?.quality,
            stepCount = stepCount
        )
    }

    private const val SOURCE_HEALTH_CONNECT = "health_connect"
}
