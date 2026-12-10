package app.lifeos.core.sleep

import app.lifeos.collectors.usage.AppSessionPayload
import app.lifeos.collectors.usage.UsageEventType
import app.lifeos.core.model.EventEnvelope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Pure Kotlin passive sleep estimation engine (v1).
 *
 * Algorithm (per docs/DATA_SCHEMA.md Section 5):
 * 1. Evaluates the night window [20:00 previous evening, 14:00 night_date] in the provided ZoneId.
 * 2. Vetoes the night (returns no primary night) if DEVICE_SHUTDOWN -> DEVICE_STARTUP shows the
 *    phone was powered off for the window. Missing WorkManager heartbeats never veto a night.
 * 3. Builds active intervals from screen and app-session events, inverts to inactivity gaps, and
 *    merges gaps separated by < 20 minutes of activity when followed by sustained sleep
 *    (counting each merged interruption as an awakening).
 * 4. Selects the longest merged gap >= 3 hours as the primary night; detects 30..180 minute gaps
 *    between 11:00 and 19:00 local on night_date (bounded by observed activity) as nap candidates.
 * 5. Applies learned calibration offsets (`bedTs = gapStart + bedOffsetMs`,
 *    `wakeTs = gapEnd - wakeOffsetMs`).
 * 6. Fuses with Google Sleep API segments when overlap >= 70%, raising confidence; lowers
 *    confidence when Sleep API strongly disagrees, or falls back to gap-only estimation.
 */
object SleepEngine {

    const val ENGINE_VERSION = 1

    const val WINDOW_START_HOUR = 20
    const val WINDOW_END_HOUR = 14
    const val NAP_WINDOW_START_HOUR = 11
    const val NAP_WINDOW_END_HOUR = 19

    const val MERGE_GAP_MAX_INTERRUPTION_MS = 20 * 60_000L
    const val MIN_RETURN_TO_SLEEP_MS = 30 * 60_000L
    const val MAX_TOTAL_INTERRUPTION_MS = 30 * 60_000L
    const val MAX_MERGED_AWAKENINGS = 4
    const val MIN_PRIMARY_NIGHT_MS = 3 * 3_600_000L
    const val MIN_NAP_MS = 30 * 60_000L
    const val MAX_NAP_MS = 180 * 60_000L
    const val SLEEP_API_MIN_OVERLAP_RATIO = 0.70

    private const val RETURN_TO_SLEEP_MULTIPLIER = 4L
    private const val BRIEF_UNLOCK_PULSE_MS = 5 * 60_000L
    private const val POWER_OFF_VETO_RATIO = 0.50
    private const val BLEND_GAP_WEIGHT = 0.60
    private const val BLEND_API_WEIGHT = 0.40

    private val json: Json = EventEnvelope.DefaultJson

    private data class MergedGap(
        val startTs: Long,
        val endTs: Long,
        val awakenings: Int
    ) {
        val durationMs: Long get() = (endTs - startTs).coerceAtLeast(0L)
    }

    /**
     * Derives the standard [20:00 previous evening, 14:00 night_date] UTC epoch range
     * in [zoneId], handling DST transitions cleanly.
     */
    fun deriveNightWindow(
        nightDate: String,
        zoneId: String
    ): Pair<Long, Long> {
        val date = LocalDate.parse(nightDate)
        val zone = ZoneId.of(zoneId)
        val startTs = date.minusDays(1)
            .atTime(WINDOW_START_HOUR, 0)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
        val endTs = date
            .atTime(WINDOW_END_HOUR, 0)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
        return startTs to endTs
    }

    fun estimate(input: SleepEngineInput): SleepEngineOutput {
        val zone = runCatching { ZoneId.of(input.zoneId) }.getOrDefault(ZoneOffset.UTC)
        val date = LocalDate.parse(input.nightDate)

        val windowStart = input.windowStartTs
        val windowEnd = input.windowEndTs
        if (windowEnd <= windowStart) {
            return SleepEngineOutput(primaryNight = null)
        }

        val napWindowStart = date
            .atTime(NAP_WINDOW_START_HOUR, 0)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
        val napWindowEnd = date
            .atTime(NAP_WINDOW_END_HOUR, 0)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

        // Only extend evaluation beyond windowEnd up to the latest observed afternoon event
        // (capped at 19:00) so missing afternoon data never creates a false trailing nap.
        val latestEventTs = maxOf(
            input.screenEvents.maxOfOrNull { it.tsUtc } ?: windowEnd,
            input.appSessions.maxOfOrNull { event ->
                decodeAppSession(event)?.endTs ?: event.tsUtc
            } ?: windowEnd
        )
        val evaluationEnd = maxOf(windowEnd, minOf(napWindowEnd, latestEventTs))

        val powerIntervals = extractPowerIntervals(
            screenEvents = input.screenEvents,
            rangeStart = windowStart,
            rangeEnd = evaluationEnd
        )

        val windowDurationMs = (windowEnd - windowStart).toDouble()
        val windowPowerOffMs = computeOverlapWithIntervals(
            targetStart = windowStart,
            targetEnd = windowEnd,
            intervals = powerIntervals.map { it.shutdownTs to (it.startupTs ?: evaluationEnd) }
        )
        val windowVetoedByPowerOff = (windowPowerOffMs / windowDurationMs) >= POWER_OFF_VETO_RATIO

        val activeIntervals = buildActiveIntervals(
            screenEvents = input.screenEvents,
            appSessions = input.appSessions,
            powerIntervals = powerIntervals,
            rangeStart = windowStart,
            rangeEnd = evaluationEnd
        )

        val blockedIntervals = mergeTimeRanges(
            activeIntervals.map { it.startTs to it.endTs } +
                powerIntervals.map { it.shutdownTs to (it.startupTs ?: evaluationEnd) },
            clampStart = windowStart,
            clampEnd = evaluationEnd
        )

        val rawGaps = invertToGaps(
            blockedRanges = blockedIntervals,
            rangeStart = windowStart,
            rangeEnd = evaluationEnd
        )

        val mergedGaps = mergeAdjacentGaps(
            rawGaps = rawGaps,
            powerIntervals = powerIntervals,
            evaluationEnd = evaluationEnd
        )

        // Primary night: longest merged gap within [windowStart, windowEnd] >= 3 hours.
        val nightCandidates = mergedGaps.mapNotNull { gap ->
            val clampedStart = maxOf(gap.startTs, windowStart)
            val clampedEnd = minOf(gap.endTs, windowEnd)
            val duration = clampedEnd - clampedStart
            if (duration >= MIN_PRIMARY_NIGHT_MS) {
                MergedGap(
                    startTs = clampedStart,
                    endTs = clampedEnd,
                    awakenings = gap.awakenings
                )
            } else {
                null
            }
        }

        val primaryGap = nightCandidates.maxWithOrNull(
            compareBy<MergedGap>(
                { gap ->
                    scorePrimaryCandidate(
                        gap = gap,
                        sleepApiClassifies = input.sleepApiClassifies,
                        nextAlarmTs = input.nextAlarmTs,
                        overnightCharging = input.overnightCharging
                    )
                },
                { it.durationMs },
                { -it.startTs }
            )
        )

        // Check if power-off covers the primary candidate or >= 50% of the night window.
        val primaryPowerOffVeto = if (primaryGap != null) {
            val gapPowerOffMs = computeOverlapWithIntervals(
                targetStart = primaryGap.startTs,
                targetEnd = primaryGap.endTs,
                intervals = powerIntervals.map { it.shutdownTs to (it.startupTs ?: evaluationEnd) }
            )
            windowVetoedByPowerOff ||
                (gapPowerOffMs.toDouble() / primaryGap.durationMs.toDouble()) >= POWER_OFF_VETO_RATIO
        } else {
            windowVetoedByPowerOff
        }

        if (primaryPowerOffVeto) {
            return SleepEngineOutput(
                primaryNight = null,
                naps = emptyList(),
                vetoedByPowerOff = true
            )
        }

        val primaryResult = primaryGap?.let { gap ->
            buildPrimaryNightResult(
                nightDate = input.nightDate,
                gap = gap,
                sleepApiSegments = input.sleepApiSegments,
                sleepApiClassifies = input.sleepApiClassifies,
                calibrationOffsets = input.calibrationOffsets
            )
        }

        // Nap candidates: 30..180 minute gaps between 11:00 and 19:00 local, excluding primary night.
        // Must be bounded on both sides by observed activity so unclosed trailing gaps at
        // evaluationEnd (14:00) do not produce false daytime naps.
        val naps = mergedGaps.mapNotNull { gap ->
            if (gap.startTs <= windowStart || gap.endTs >= evaluationEnd) {
                return@mapNotNull null
            }

            val overlapsPrimary = primaryGap != null &&
                gap.startTs < primaryGap.endTs &&
                gap.endTs > primaryGap.startTs
            if (overlapsPrimary) return@mapNotNull null

            val napStart = maxOf(gap.startTs, napWindowStart)
            val napEnd = minOf(gap.endTs, napWindowEnd)
            val napDuration = napEnd - napStart
            if (napDuration in MIN_NAP_MS..MAX_NAP_MS) {
                SleepCandidateResult(
                    nightDate = input.nightDate,
                    bedTs = napStart,
                    wakeTs = napEnd,
                    estimatedBedTs = napStart,
                    estimatedWakeTs = napEnd,
                    confidence = 0.60f,
                    awakenings = gap.awakenings,
                    nap = true,
                    engineVersion = ENGINE_VERSION,
                    usedSleepApi = false
                )
            } else {
                null
            }
        }

        return SleepEngineOutput(
            primaryNight = primaryResult,
            naps = naps,
            vetoedByPowerOff = false
        )
    }

    private fun scorePrimaryCandidate(
        gap: MergedGap,
        sleepApiClassifies: List<SleepApiClassifyInput>,
        nextAlarmTs: Long?,
        overnightCharging: Boolean
    ): Long {
        var score = gap.durationMs
        val inGap = sleepApiClassifies.filter { it.tsUtc in gap.startTs..gap.endTs }
        if (inGap.isNotEmpty()) {
            val restfulRatio = inGap.count { it.confidence >= 70 && it.motion <= 2 && it.light <= 2 }
                .toDouble() / inGap.size.toDouble()
            score += (restfulRatio * 90 * 60_000L).toLong()
        }
        if (nextAlarmTs != null && nextAlarmTs in (gap.endTs - 90 * 60_000L)..(gap.endTs + 60 * 60_000L)) {
            score += 60 * 60_000L
        }
        if (overnightCharging) {
            score += 20 * 60_000L
        }
        return score
    }

    private fun buildPrimaryNightResult(
        nightDate: String,
        gap: MergedGap,
        sleepApiSegments: List<SleepApiSegmentInput>,
        sleepApiClassifies: List<SleepApiClassifyInput>,
        calibrationOffsets: SleepCalibrationOffsets
    ): SleepCandidateResult {
        val rawGapBed = gap.startTs
        val rawGapWake = gap.endTs

        val adjustedGapBed = rawGapBed + calibrationOffsets.bedOffsetMs
        val adjustedGapWake = rawGapWake - calibrationOffsets.wakeOffsetMs
        val validCalibrated = adjustedGapWake > adjustedGapBed

        val calGapBed = if (validCalibrated) adjustedGapBed else rawGapBed
        val calGapWake = if (validCalibrated) adjustedGapWake else rawGapWake

        val successfulSegments = sleepApiSegments.filter {
            it.status == SleepApiSegmentInput.STATUS_SUCCESSFUL && it.endTs > it.startTs
        }

        var bestSegment: SleepApiSegmentInput? = null
        var bestOverlapMs = 0L
        for (seg in successfulSegments) {
            val overlapStart = maxOf(rawGapBed, seg.startTs)
            val overlapEnd = minOf(rawGapWake, seg.endTs)
            val overlapMs = (overlapEnd - overlapStart).coerceAtLeast(0L)
            if (overlapMs > bestOverlapMs) {
                bestOverlapMs = overlapMs
                bestSegment = seg
            }
        }

        if (bestSegment != null && bestOverlapMs > 0L) {
            val gapDuration = (rawGapWake - rawGapBed).coerceAtLeast(1L).toDouble()
            val overlapRatio = bestOverlapMs.toDouble() / gapDuration

            if (overlapRatio >= SLEEP_API_MIN_OVERLAP_RATIO) {
                val unionStart = minOf(rawGapBed, bestSegment.startTs)
                val unionEnd = maxOf(rawGapWake, bestSegment.endTs)
                val iou = bestOverlapMs.toDouble() / (unionEnd - unionStart).coerceAtLeast(1L).toDouble()

                val blendedBed = (calGapBed * BLEND_GAP_WEIGHT + bestSegment.startTs * BLEND_API_WEIGHT).toLong()
                val blendedWake = (calGapWake * BLEND_GAP_WEIGHT + bestSegment.endTs * BLEND_API_WEIGHT).toLong()
                val uncalibratedBlendedBed = (rawGapBed * BLEND_GAP_WEIGHT + bestSegment.startTs * BLEND_API_WEIGHT).toLong()
                val uncalibratedBlendedWake = (rawGapWake * BLEND_GAP_WEIGHT + bestSegment.endTs * BLEND_API_WEIGHT).toLong()

                val finalBed = if (blendedWake > blendedBed) blendedBed else calGapBed
                val finalWake = if (blendedWake > blendedBed) blendedWake else calGapWake
                val estBed = if (uncalibratedBlendedWake > uncalibratedBlendedBed) uncalibratedBlendedBed else rawGapBed
                val estWake = if (uncalibratedBlendedWake > uncalibratedBlendedBed) uncalibratedBlendedWake else rawGapWake

                val confidence = (0.88f + (0.07f * iou.toFloat()) - (0.02f * gap.awakenings))
                    .coerceIn(0.75f, 0.96f)

                return SleepCandidateResult(
                    nightDate = nightDate,
                    bedTs = finalBed,
                    wakeTs = finalWake,
                    estimatedBedTs = estBed,
                    estimatedWakeTs = estWake,
                    confidence = confidence,
                    awakenings = gap.awakenings,
                    nap = false,
                    engineVersion = ENGINE_VERSION,
                    usedSleepApi = true
                )
            } else {
                // Sleep API segment disagrees strongly with inactivity gap; lower confidence.
                val confidence = (0.52f - (0.02f * gap.awakenings)).coerceIn(0.40f, 0.58f)
                return SleepCandidateResult(
                    nightDate = nightDate,
                    bedTs = calGapBed,
                    wakeTs = calGapWake,
                    estimatedBedTs = rawGapBed,
                    estimatedWakeTs = rawGapWake,
                    confidence = confidence,
                    awakenings = gap.awakenings,
                    nap = false,
                    engineVersion = ENGINE_VERSION,
                    usedSleepApi = true
                )
            }
        }

        // Gap-only fallback (no overlapping Sleep API segment).
        val inGapClassifies = sleepApiClassifies.filter { it.tsUtc in rawGapBed..rawGapWake }
        val classifyBoost = if (inGapClassifies.isNotEmpty()) {
            val highConfRatio = inGapClassifies.count { it.confidence >= 75 }.toFloat() /
                inGapClassifies.size.toFloat()
            0.04f * highConfRatio
        } else {
            0f
        }

        val confidence = (0.72f + classifyBoost - (0.03f * gap.awakenings))
            .coerceIn(0.55f, 0.78f)

        return SleepCandidateResult(
            nightDate = nightDate,
            bedTs = calGapBed,
            wakeTs = calGapWake,
            estimatedBedTs = rawGapBed,
            estimatedWakeTs = rawGapWake,
            confidence = confidence,
            awakenings = gap.awakenings,
            nap = false,
            engineVersion = ENGINE_VERSION,
            usedSleepApi = false
        )
    }

    private fun extractPowerIntervals(
        screenEvents: List<EventEnvelope>,
        rangeStart: Long,
        rangeEnd: Long
    ): List<SleepPowerInterval> {
        val sorted = screenEvents.sortedBy { it.tsUtc }
        val result = mutableListOf<SleepPowerInterval>()
        var pendingShutdownTs: Long? = null

        for (event in sorted) {
            when (event.type) {
                UsageEventType.DEVICE_SHUTDOWN.name -> {
                    if (pendingShutdownTs == null) {
                        pendingShutdownTs = event.tsUtc
                    }
                }

                UsageEventType.DEVICE_STARTUP.name -> {
                    val start = pendingShutdownTs ?: rangeStart
                    if (event.tsUtc > start) {
                        result.add(SleepPowerInterval(shutdownTs = start, startupTs = event.tsUtc))
                    }
                    pendingShutdownTs = null
                }
            }
        }

        val trailingShutdown = pendingShutdownTs
        if (trailingShutdown != null && trailingShutdown < rangeEnd) {
            result.add(SleepPowerInterval(shutdownTs = trailingShutdown, startupTs = rangeEnd))
        }

        return result
    }

    private fun buildActiveIntervals(
        screenEvents: List<EventEnvelope>,
        appSessions: List<EventEnvelope>,
        powerIntervals: List<SleepPowerInterval>,
        rangeStart: Long,
        rangeEnd: Long
    ): List<SleepActivityInterval> {
        val intervals = mutableListOf<SleepActivityInterval>()

        fun isDuringPowerOff(ts: Long): Boolean =
            powerIntervals.any { power ->
                val end = power.startupTs ?: rangeEnd
                ts in power.shutdownTs until end
            }

        val sortedScreen = screenEvents.sortedWith(compareBy<EventEnvelope>({ it.tsUtc }, { it.id }))
        var screenOnStart: Long? = null

        for (event in sortedScreen) {
            when (event.type) {
                UsageEventType.DEVICE_SHUTDOWN.name -> {
                    val start = screenOnStart
                    if (start != null && event.tsUtc > start) {
                        intervals.add(SleepActivityInterval(start, event.tsUtc, "screen"))
                    }
                    screenOnStart = null
                }

                UsageEventType.SCREEN_INTERACTIVE.name -> {
                    if (!isDuringPowerOff(event.tsUtc) && screenOnStart == null) {
                        screenOnStart = event.tsUtc
                    }
                }

                UsageEventType.SCREEN_NON_INTERACTIVE.name -> {
                    if (!isDuringPowerOff(event.tsUtc)) {
                        val start = screenOnStart ?: rangeStart
                        if (event.tsUtc > start) {
                            intervals.add(SleepActivityInterval(start, event.tsUtc, "screen"))
                        }
                        screenOnStart = null
                    }
                }

                // KEYGUARD_HIDDEN indicates an actual device unlock even if SCREEN_INTERACTIVE
                // preceded the window boundary. Passive KEYGUARD_SHOWN events (lockscreen/AOD)
                // without screen interaction are intentionally ignored so they do not fragment sleep.
                UsageEventType.KEYGUARD_HIDDEN.name -> {
                    if (!isDuringPowerOff(event.tsUtc) && screenOnStart == null) {
                        val pulseEnd = minOf(event.tsUtc + BRIEF_UNLOCK_PULSE_MS, rangeEnd)
                        if (pulseEnd > event.tsUtc) {
                            intervals.add(SleepActivityInterval(event.tsUtc, pulseEnd, "keyguard"))
                        }
                    }
                }
            }
        }

        val trailingScreenStart = screenOnStart
        if (trailingScreenStart != null && trailingScreenStart < rangeEnd) {
            intervals.add(SleepActivityInterval(trailingScreenStart, rangeEnd, "screen"))
        }

        for (event in appSessions) {
            val payload = decodeAppSession(event)
            if (payload != null && payload.endTs > payload.startTs) {
                intervals.add(
                    SleepActivityInterval(
                        startTs = payload.startTs,
                        endTs = payload.endTs,
                        source = "app_session"
                    )
                )
            }
        }

        return intervals
    }

    private fun decodeAppSession(event: EventEnvelope): AppSessionPayload? =
        runCatching {
            json.decodeFromJsonElement<AppSessionPayload>(event.payload)
        }.getOrNull()

    private fun mergeTimeRanges(
        ranges: List<Pair<Long, Long>>,
        clampStart: Long,
        clampEnd: Long
    ): List<Pair<Long, Long>> {
        val clamped = ranges.mapNotNull { (start, end) ->
            val s = maxOf(start, clampStart)
            val e = minOf(end, clampEnd)
            if (e > s) s to e else null
        }.sortedWith(compareBy<Pair<Long, Long>>({ it.first }, { it.second }))

        if (clamped.isEmpty()) return emptyList()

        val merged = mutableListOf<Pair<Long, Long>>()
        var curStart = clamped[0].first
        var curEnd = clamped[0].second

        for (i in 1 until clamped.size) {
            val (nextStart, nextEnd) = clamped[i]
            if (nextStart <= curEnd) {
                curEnd = maxOf(curEnd, nextEnd)
            } else {
                merged.add(curStart to curEnd)
                curStart = nextStart
                curEnd = nextEnd
            }
        }
        merged.add(curStart to curEnd)
        return merged
    }

    private fun invertToGaps(
        blockedRanges: List<Pair<Long, Long>>,
        rangeStart: Long,
        rangeEnd: Long
    ): List<MergedGap> {
        val gaps = mutableListOf<MergedGap>()
        var cursor = rangeStart

        for ((blockStart, blockEnd) in blockedRanges) {
            if (blockStart > cursor) {
                gaps.add(MergedGap(startTs = cursor, endTs = blockStart, awakenings = 0))
            }
            cursor = maxOf(cursor, blockEnd)
        }
        if (rangeEnd > cursor) {
            gaps.add(MergedGap(startTs = cursor, endTs = rangeEnd, awakenings = 0))
        }
        return gaps
    }

    private fun mergeAdjacentGaps(
        rawGaps: List<MergedGap>,
        powerIntervals: List<SleepPowerInterval>,
        evaluationEnd: Long
    ): List<MergedGap> {
        if (rawGaps.isEmpty()) return emptyList()

        val result = mutableListOf<MergedGap>()
        var curStart = rawGaps[0].startTs
        var curEnd = rawGaps[0].endTs
        var awakenings = 0
        var cumulativeInterruptionMs = 0L

        for (i in 1 until rawGaps.size) {
            val next = rawGaps[i]
            val interruptionMs = next.startTs - curEnd
            val crossesPowerOff = powerIntervals.any { power ->
                val pEnd = power.startupTs ?: evaluationEnd
                power.shutdownTs < next.startTs && pEnd > curEnd
            }
            val minSubsequentSleepMs = maxOf(
                MIN_RETURN_TO_SLEEP_MS,
                interruptionMs * RETURN_TO_SLEEP_MULTIPLIER
            )
            val canMerge = !crossesPowerOff &&
                interruptionMs in 1 until MERGE_GAP_MAX_INTERRUPTION_MS &&
                next.durationMs >= minSubsequentSleepMs &&
                awakenings < MAX_MERGED_AWAKENINGS &&
                (cumulativeInterruptionMs + interruptionMs) <= MAX_TOTAL_INTERRUPTION_MS

            if (canMerge) {
                curEnd = next.endTs
                awakenings += 1
                cumulativeInterruptionMs += interruptionMs
            } else {
                result.add(MergedGap(curStart, curEnd, awakenings))
                curStart = next.startTs
                curEnd = next.endTs
                awakenings = 0
                cumulativeInterruptionMs = 0L
            }
        }
        result.add(MergedGap(curStart, curEnd, awakenings))
        return result
    }

    private fun computeOverlapWithIntervals(
        targetStart: Long,
        targetEnd: Long,
        intervals: List<Pair<Long, Long>>
    ): Long {
        val merged = mergeTimeRanges(intervals, clampStart = targetStart, clampEnd = targetEnd)
        return merged.sumOf { (s, e) -> (e - s).coerceAtLeast(0L) }
    }
}

/**
 * Pure Kotlin calibration engine computing median bed and wake offsets from verified nights.
 *
 * Rules (per docs/DATA_SCHEMA.md Section 5.7):
 * - Uses only verified primary nights (`verified == true && nap == false`).
 * - Requires at least 5 verified nights; otherwise returns 0 offsets.
 * - Clips learned offsets to ±45 minutes (`±2_700_000L` ms).
 */
object SleepCalibrationEngine {

    const val MIN_VERIFIED_NIGHTS = 5
    const val MAX_OFFSET_MS = 45 * 60_000L

    fun computeOffsets(samples: List<VerifiedNightCalibrationSample>): SleepCalibrationOffsets {
        val valid = samples.filter { it.verified && !it.nap }
        if (valid.size < MIN_VERIFIED_NIGHTS) {
            return SleepCalibrationOffsets(
                bedOffsetMs = 0L,
                wakeOffsetMs = 0L,
                verifiedNightCount = valid.size
            )
        }

        val bedDeltas = valid.map { it.confirmedBedTs - it.estimatedBedTs }.sorted()
        val wakeDeltas = valid.map { it.estimatedWakeTs - it.confirmedWakeTs }.sorted()

        val medianBed = median(bedDeltas).coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)
        val medianWake = median(wakeDeltas).coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)

        return SleepCalibrationOffsets(
            bedOffsetMs = medianBed,
            wakeOffsetMs = medianWake,
            verifiedNightCount = valid.size
        )
    }

    private fun median(sorted: List<Long>): Long {
        val size = sorted.size
        val mid = size / 2
        return if (size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2L
        }
    }
}
