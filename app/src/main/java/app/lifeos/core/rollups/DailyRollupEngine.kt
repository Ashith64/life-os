package app.lifeos.core.rollups

import app.lifeos.collectors.notifications.NotifCountPayload
import app.lifeos.collectors.steps.StepsPayload
import app.lifeos.collectors.usage.AppSessionPayload
import app.lifeos.collectors.usage.UsageEventType
import app.lifeos.collectors.web.WebVisitPayload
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

        // 4. Check-ins, Websites, Notifications, and Steps
        val moods = mutableListOf<Int>()
        val energies = mutableListOf<Int>()
        val stresses = mutableListOf<Int>()
        var checkInCount = 0

        val domainCounts = mutableMapOf<String, Int>()
        var webVisitCount = 0
        var webUnavailableCount = 0
        var notificationCount = 0
        var stepCount = 0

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

                EventStreams.WEB -> {
                    val payload = runCatching {
                        json.decodeFromJsonElement<WebVisitPayload>(event.payload)
                    }.getOrNull() ?: continue
                    when (payload.status) {
                        WebVisitPayload.STATUS_OK -> {
                            val domain = payload.domain?.trim().orEmpty()
                            if (domain.isNotEmpty()) {
                                webVisitCount++
                                domainCounts[domain] = (domainCounts[domain] ?: 0) + 1
                            }
                        }

                        WebVisitPayload.STATUS_URL_UNAVAILABLE -> webUnavailableCount++
                    }
                }

                EventStreams.NOTIF_COUNT -> {
                    val payload = runCatching {
                        json.decodeFromJsonElement<NotifCountPayload>(event.payload)
                    }.getOrNull() ?: continue
                    notificationCount += payload.count.coerceAtLeast(0)
                }

                EventStreams.STEPS -> {
                    val payload = runCatching {
                        json.decodeFromJsonElement<StepsPayload>(event.payload)
                    }.getOrNull() ?: continue
                    stepCount += payload.deltaSteps.coerceAtLeast(0)
                }
            }
        }

        val topDomains = domainCounts.entries
            .map { (domain, count) -> DomainVisitSummary(domain, count) }
            .sortedWith(
                compareByDescending<DomainVisitSummary> { it.visitCount }
                    .thenBy { it.domain }
            )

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
            webVisitCount = webVisitCount,
            webUnavailableCount = webUnavailableCount,
            topDomains = topDomains,
            notificationCount = notificationCount,
            stepCount = stepCount
        )
    }
}
