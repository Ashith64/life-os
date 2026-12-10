package app.lifeos.collectors.usage

import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.time.DayCutoff
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

@Serializable
data class ScreenEventPayload(
    @SerialName("package_name")
    val packageName: String = ""
)

@Serializable
data class AppSessionPayload(
    @SerialName("package_name")
    val packageName: String,
    @SerialName("start_ts")
    val startTs: Long,
    @SerialName("end_ts")
    val endTs: Long,
    @SerialName("duration_ms")
    val durationMs: Long,
    @SerialName("close_reason")
    val closeReason: String
)

data class UsageCollectionOutput(
    val screenEvents: List<EventEnvelope>,
    val appSessionEvents: List<EventEnvelope>,
    val nextState: OpenSessionState,
    val affectedLocalDates: Set<String>
) {
    val allEvents: List<EventEnvelope>
        get() = screenEvents + appSessionEvents
}

/**
 * Pure Kotlin usage event ingestion and app-session state machine.
 *
 * Rules (per docs/DATA_SCHEMA.md Section 4):
 * - De-duplicates raw events on (tsUtc, type, packageName, className).
 * - Skips events already processed at or before [OpenSessionState.lastProcessedTs].
 * - Uses deterministic UUIDs so re-ingesting overlapping windows is idempotent in Room.
 * - Tracks active activity classes within the foreground package so intra-app activity
 *   transitions do not prematurely close an open session.
 * - Closes any open app session on SCREEN_NON_INTERACTIVE or DEVICE_SHUTDOWN.
 * - Ignores app resume/pause/stop events and screen-interactive state changes between
 *   DEVICE_SHUTDOWN and DEVICE_STARTUP.
 * - Splits completed app sessions cleanly across logical-day cutoff boundaries.
 */
object UsageCollectorEngine {

    const val SOURCE_USAGE_STATS = "usage_stats"
    const val TYPE_APP_SESSION = "APP_SESSION"
    const val CLOSE_REASON_SWITCHED_APP = "SWITCHED_APP"
    const val CLOSE_REASON_CHECKPOINT = "CHECKPOINT"

    val DEFAULT_EXCLUDED_PACKAGES: Set<String> = setOf(
        "com.android.systemui",
        "com.samsung.android.app.aodservice"
    )

    private val json: Json = EventEnvelope.DefaultJson

    private data class DedupeKey(
        val tsUtc: Long,
        val type: UsageEventType,
        val packageName: String,
        val className: String?
    )

    fun process(
        rawEvents: List<RawUsageEvent>,
        previousState: OpenSessionState,
        tzOffsetMinProvider: (Long) -> Int,
        cutoffHour: Int = DayCutoff.DEFAULT_CUTOFF_HOUR,
        appVersion: String,
        excludedPackages: Set<String> = emptySet(),
        checkpointTs: Long? = null
    ): UsageCollectionOutput {
        val deduplicated = rawEvents
            .asSequence()
            .filter { event ->
                previousState.lastProcessedTs == 0L || event.tsUtc > previousState.lastProcessedTs
            }
            .distinctBy { DedupeKey(it.tsUtc, it.type, it.packageName, it.className) }
            .sortedWith(
                compareBy<RawUsageEvent>(
                    { it.tsUtc },
                    { it.type.sortOrder },
                    { it.packageName },
                    { it.className.orEmpty() }
                )
            )
            .toList()

        val screenEvents = mutableListOf<EventEnvelope>()
        val appSessionEvents = mutableListOf<EventEnvelope>()
        val affectedDates = mutableSetOf<String>()

        var openAppPackage = previousState.openAppPackage
        var openAppStartTs = previousState.openAppStartTs
        val activeAppClasses = previousState.activeAppClasses.toMutableSet()
        var isScreenInteractive = previousState.isScreenInteractive
        var isPoweredOff = previousState.isPoweredOff
        var lastProcessedTs = previousState.lastProcessedTs

        fun emitAppSessionSegments(
            packageName: String,
            sessionStartTs: Long,
            sessionEndTs: Long,
            closeReason: String
        ) {
            if (sessionEndTs <= sessionStartTs || packageName.isBlank()) return

            var segStart = sessionStartTs
            while (segStart < sessionEndTs) {
                val tzOffsetMin = tzOffsetMinProvider(segStart)
                val localDate = DayCutoff.deriveLocalDate(segStart, tzOffsetMin, cutoffHour)
                val offset = ZoneOffset.ofTotalSeconds(tzOffsetMin * 60)
                val nextBoundaryUtc = LocalDate.parse(localDate)
                    .plusDays(1)
                    .atTime(cutoffHour, 0)
                    .toInstant(offset)
                    .toEpochMilli()

                val segEnd = if (nextBoundaryUtc > segStart) {
                    minOf(sessionEndTs, nextBoundaryUtc)
                } else {
                    sessionEndTs
                }

                val durationMs = segEnd - segStart
                if (durationMs > 0L) {
                    val payload = AppSessionPayload(
                        packageName = packageName,
                        startTs = segStart,
                        endTs = segEnd,
                        durationMs = durationMs,
                        closeReason = closeReason
                    )
                    val id = deterministicId(
                        "app_session|$packageName|$segStart|$segEnd|$closeReason"
                    )
                    appSessionEvents.add(
                        EventEnvelope(
                            id = id,
                            tsUtc = segStart,
                            tzOffsetMin = tzOffsetMin,
                            localDate = localDate,
                            stream = EventStreams.APP_SESSION,
                            type = TYPE_APP_SESSION,
                            payload = json.encodeToJsonElement(payload),
                            source = SOURCE_USAGE_STATS,
                            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                            appVersion = appVersion
                        )
                    )
                    affectedDates.add(localDate)
                }

                if (segEnd <= segStart) break
                segStart = segEnd
            }
        }

        fun closeOpenSession(endTs: Long, closeReason: String) {
            val pkg = openAppPackage
            val startTs = openAppStartTs
            if (pkg != null && startTs != null) {
                emitAppSessionSegments(
                    packageName = pkg,
                    sessionStartTs = startTs,
                    sessionEndTs = endTs,
                    closeReason = closeReason
                )
            }
            openAppPackage = null
            openAppStartTs = null
            activeAppClasses.clear()
        }

        fun emitScreenEvent(event: RawUsageEvent) {
            val tzOffsetMin = tzOffsetMinProvider(event.tsUtc)
            val localDate = DayCutoff.deriveLocalDate(event.tsUtc, tzOffsetMin, cutoffHour)
            val id = deterministicId(
                "screen|${event.tsUtc}|${event.type.name}|${event.packageName}"
            )
            screenEvents.add(
                EventEnvelope(
                    id = id,
                    tsUtc = event.tsUtc,
                    tzOffsetMin = tzOffsetMin,
                    localDate = localDate,
                    stream = EventStreams.SCREEN,
                    type = event.type.name,
                    payload = json.encodeToJsonElement(
                        ScreenEventPayload(packageName = event.packageName)
                    ),
                    source = SOURCE_USAGE_STATS,
                    schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                    appVersion = appVersion
                )
            )
            affectedDates.add(localDate)
        }

        for (event in deduplicated) {
            if (event.tsUtc > lastProcessedTs) {
                lastProcessedTs = event.tsUtc
            }

            when (event.type) {
                UsageEventType.DEVICE_SHUTDOWN -> {
                    emitScreenEvent(event)
                    closeOpenSession(
                        endTs = event.tsUtc,
                        closeReason = UsageEventType.DEVICE_SHUTDOWN.name
                    )
                    isScreenInteractive = false
                    isPoweredOff = true
                }

                UsageEventType.DEVICE_STARTUP -> {
                    emitScreenEvent(event)
                    openAppPackage = null
                    openAppStartTs = null
                    activeAppClasses.clear()
                    isScreenInteractive = false
                    isPoweredOff = false
                }

                UsageEventType.SCREEN_INTERACTIVE -> {
                    emitScreenEvent(event)
                    if (!isPoweredOff) {
                        isScreenInteractive = true
                    }
                }

                UsageEventType.SCREEN_NON_INTERACTIVE -> {
                    emitScreenEvent(event)
                    closeOpenSession(
                        endTs = event.tsUtc,
                        closeReason = UsageEventType.SCREEN_NON_INTERACTIVE.name
                    )
                    isScreenInteractive = false
                }

                UsageEventType.KEYGUARD_SHOWN -> {
                    emitScreenEvent(event)
                    closeOpenSession(
                        endTs = event.tsUtc,
                        closeReason = UsageEventType.KEYGUARD_SHOWN.name
                    )
                }

                UsageEventType.KEYGUARD_HIDDEN -> {
                    emitScreenEvent(event)
                }

                UsageEventType.ACTIVITY_RESUMED -> {
                    if (isPoweredOff || event.packageName.isBlank()) continue
                    if (event.packageName in excludedPackages) {
                        if (openAppPackage != null && openAppStartTs != null) {
                            closeOpenSession(
                                endTs = event.tsUtc,
                                closeReason = CLOSE_REASON_SWITCHED_APP
                            )
                        }
                        continue
                    }
                    if (openAppPackage == event.packageName && openAppStartTs != null) {
                        event.className?.let { activeAppClasses.add(it) }
                        continue
                    }
                    if (openAppPackage != null && openAppStartTs != null) {
                        closeOpenSession(
                            endTs = event.tsUtc,
                            closeReason = CLOSE_REASON_SWITCHED_APP
                        )
                    }
                    openAppPackage = event.packageName
                    openAppStartTs = event.tsUtc
                    activeAppClasses.clear()
                    event.className?.let { activeAppClasses.add(it) }
                }

                UsageEventType.ACTIVITY_PAUSED,
                UsageEventType.ACTIVITY_STOPPED -> {
                    if (isPoweredOff || event.packageName.isBlank()) continue
                    if (openAppPackage == event.packageName && openAppStartTs != null) {
                        val className = event.className
                        if (className == null || activeAppClasses.isEmpty()) {
                            closeOpenSession(
                                endTs = event.tsUtc,
                                closeReason = event.type.name
                            )
                        } else {
                            activeAppClasses.remove(className)
                            if (activeAppClasses.isEmpty()) {
                                closeOpenSession(
                                    endTs = event.tsUtc,
                                    closeReason = event.type.name
                                )
                            }
                        }
                    }
                }
            }
        }

        val activePkg = openAppPackage
        val activeStart = openAppStartTs
        if (checkpointTs != null &&
            activePkg != null &&
            activeStart != null &&
            activePkg !in excludedPackages &&
            !isPoweredOff &&
            checkpointTs > activeStart
        ) {
            emitAppSessionSegments(
                packageName = activePkg,
                sessionStartTs = activeStart,
                sessionEndTs = checkpointTs,
                closeReason = CLOSE_REASON_CHECKPOINT
            )
            openAppStartTs = checkpointTs
            if (checkpointTs > lastProcessedTs) {
                lastProcessedTs = checkpointTs
            }
        }

        val nextState = OpenSessionState(
            openAppPackage = openAppPackage,
            openAppStartTs = openAppStartTs,
            activeAppClasses = activeAppClasses.toSet(),
            isScreenInteractive = isScreenInteractive,
            isPoweredOff = isPoweredOff,
            lastProcessedTs = lastProcessedTs
        )

        return UsageCollectionOutput(
            screenEvents = screenEvents,
            appSessionEvents = appSessionEvents,
            nextState = nextState,
            affectedLocalDates = affectedDates
        )
    }

    internal fun deterministicId(key: String): String =
        UUID.nameUUIDFromBytes(key.toByteArray(StandardCharsets.UTF_8)).toString()
}
