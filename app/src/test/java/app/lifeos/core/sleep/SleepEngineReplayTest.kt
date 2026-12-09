package app.lifeos.core.sleep

import app.lifeos.collectors.usage.AppSessionPayload
import app.lifeos.collectors.usage.ScreenEventPayload
import app.lifeos.collectors.usage.UsageCollectorEngine
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

class SleepEngineReplayTest {

    @Serializable
    private data class FixtureScreenEvent(
        @SerialName("ts") val ts: String,
        @SerialName("type") val type: String,
        @SerialName("package_name") val packageName: String = "android",
        @SerialName("tz_offset_min") val tzOffsetMin: Int? = null
    )

    @Serializable
    private data class FixtureAppSession(
        @SerialName("package_name") val packageName: String,
        @SerialName("start") val start: String,
        @SerialName("end") val end: String,
        @SerialName("tz_offset_min") val tzOffsetMin: Int? = null
    )

    @Serializable
    private data class FixtureSleepApiSegment(
        @SerialName("start") val start: String,
        @SerialName("end") val end: String,
        @SerialName("status") val status: Int = 0
    )

    @Serializable
    private data class SleepReplayFixture(
        @SerialName("name") val name: String,
        @SerialName("night_date") val nightDate: String,
        @SerialName("zone_id") val zoneId: String = "UTC",
        @SerialName("tz_offset_min") val tzOffsetMin: Int = 0,
        @SerialName("screen_events") val screenEvents: List<FixtureScreenEvent> = emptyList(),
        @SerialName("app_sessions") val appSessions: List<FixtureAppSession> = emptyList(),
        @SerialName("sleep_api_segments") val sleepApiSegments: List<FixtureSleepApiSegment> = emptyList(),
        @SerialName("expect_primary_night") val expectPrimaryNight: Boolean,
        @SerialName("expected_bed") val expectedBed: String? = null,
        @SerialName("expected_wake") val expectedWake: String? = null,
        @SerialName("expected_awakenings") val expectedAwakenings: Int = 0,
        @SerialName("expected_nap_count") val expectedNapCount: Int = 0,
        @SerialName("expected_nap_bed") val expectedNapBed: String? = null,
        @SerialName("expected_nap_wake") val expectedNapWake: String? = null,
        @SerialName("expect_vetoed_by_power_off") val expectVetoedByPowerOff: Boolean = false,
        @SerialName("expect_used_sleep_api") val expectUsedSleepApi: Boolean = false,
        @SerialName("min_confidence") val minConfidence: Float = 0.0f,
        @SerialName("max_confidence") val maxConfidence: Float = 1.0f
    )

    private data class ReplaySummaryRow(
        val fixture: String,
        val expectedWindow: String,
        val producedWindow: String,
        val confidenceAndAwakenings: String,
        val status: String
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val envelopeJson = EventEnvelope.DefaultJson

    private val fixtureFiles = listOf(
        "normal_night.json",
        "late_scrolling.json",
        "phone_check_3am.json",
        "no_phone_use.json",
        "powered_off.json",
        "afternoon_nap.json",
        "timezone_change.json",
        "dst_transition.json"
    )

    @Test
    fun replayAllSleepFixturesAndPrintSummaryTable() {
        val rows = mutableListOf<ReplaySummaryRow>()
        val failures = mutableListOf<String>()

        for (fileName in fixtureFiles) {
            val stream = requireNotNull(
                javaClass.classLoader?.getResourceAsStream("sleep/$fileName")
            ) { "Missing fixture sleep/$fileName" }

            val fixture = stream.bufferedReader().use { reader ->
                json.decodeFromString<SleepReplayFixture>(reader.readText())
            }

            val (windowStartTs, windowEndTs) = SleepEngine.deriveNightWindow(
                nightDate = fixture.nightDate,
                zoneId = fixture.zoneId
            )

            val screenEnvelopes = fixture.screenEvents.map { ev ->
                val ts = parseEpoch(ev.ts)
                EventEnvelope(
                    id = UUID.randomUUID().toString(),
                    tsUtc = ts,
                    tzOffsetMin = ev.tzOffsetMin ?: fixture.tzOffsetMin,
                    localDate = fixture.nightDate,
                    stream = EventStreams.SCREEN,
                    type = ev.type,
                    payload = envelopeJson.encodeToJsonElement(
                        ScreenEventPayload(packageName = ev.packageName)
                    ),
                    source = UsageCollectorEngine.SOURCE_USAGE_STATS,
                    schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                    appVersion = "test"
                )
            }

            val appSessionEnvelopes = fixture.appSessions.map { sess ->
                val startTs = parseEpoch(sess.start)
                val endTs = parseEpoch(sess.end)
                EventEnvelope(
                    id = UUID.randomUUID().toString(),
                    tsUtc = startTs,
                    tzOffsetMin = sess.tzOffsetMin ?: fixture.tzOffsetMin,
                    localDate = fixture.nightDate,
                    stream = EventStreams.APP_SESSION,
                    type = UsageCollectorEngine.TYPE_APP_SESSION,
                    payload = envelopeJson.encodeToJsonElement(
                        AppSessionPayload(
                            packageName = sess.packageName,
                            startTs = startTs,
                            endTs = endTs,
                            durationMs = endTs - startTs,
                            closeReason = "ACTIVITY_PAUSED"
                        )
                    ),
                    source = UsageCollectorEngine.SOURCE_USAGE_STATS,
                    schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                    appVersion = "test"
                )
            }

            val segments = fixture.sleepApiSegments.map { seg ->
                SleepApiSegmentInput(
                    startTs = parseEpoch(seg.start),
                    endTs = parseEpoch(seg.end),
                    status = seg.status
                )
            }

            val output = SleepEngine.estimate(
                SleepEngineInput(
                    nightDate = fixture.nightDate,
                    windowStartTs = windowStartTs,
                    windowEndTs = windowEndTs,
                    tzOffsetMinAtWindowStart = fixture.tzOffsetMin,
                    screenEvents = screenEnvelopes,
                    appSessions = appSessionEnvelopes,
                    sleepApiSegments = segments,
                    zoneId = fixture.zoneId
                )
            )

            val zone = ZoneId.of(fixture.zoneId)
            val expectedStr = if (fixture.expectPrimaryNight) {
                "${formatShort(parseEpoch(fixture.expectedBed!!), zone)} -> ${formatShort(parseEpoch(fixture.expectedWake!!), zone)}"
            } else {
                "NONE (vetoed=${fixture.expectVetoedByPowerOff})"
            }

            val primary = output.primaryNight
            val producedStr = if (primary != null) {
                "${formatShort(primary.bedTs, zone)} -> ${formatShort(primary.wakeTs, zone)}"
            } else {
                "NONE (vetoed=${output.vetoedByPowerOff})"
            }

            val confAwakeStr = if (primary != null) {
                "conf=${"%.2f".format(primary.confidence)}, awake=${primary.awakenings}, naps=${output.naps.size}"
            } else {
                "conf=0.00, awake=0, naps=${output.naps.size}"
            }

            val rowFailure = validateFixture(fixture, output)
            val status = if (rowFailure == null) "PASS" else "FAIL"
            if (rowFailure != null) {
                failures.add("${fixture.name}: $rowFailure")
            }

            rows.add(
                ReplaySummaryRow(
                    fixture = fixture.name,
                    expectedWindow = expectedStr,
                    producedWindow = producedStr,
                    confidenceAndAwakenings = confAwakeStr,
                    status = status
                )
            )
        }

        printReplayTable(rows)
        assertTrue(
            "One or more sleep replay fixtures failed:\n${failures.joinToString("\n")}",
            failures.isEmpty()
        )
    }

    @Test
    fun morningWakefulnessBurstsDoNotExtendWakeTimeOrInflateAwakenings() {
        val nightDate = "2026-12-09"
        val zoneId = "Asia/Kolkata"
        val tzOffsetMin = 330
        val (windowStartTs, windowEndTs) = SleepEngine.deriveNightWindow(nightDate, zoneId)

        val screenEvents = mutableListOf<EventEnvelope>()
        fun addScreen(iso: String, type: String) {
            screenEvents.add(
                EventEnvelope(
                    id = UUID.randomUUID().toString(),
                    tsUtc = parseEpoch(iso),
                    tzOffsetMin = tzOffsetMin,
                    localDate = nightDate,
                    stream = EventStreams.SCREEN,
                    type = type,
                    payload = envelopeJson.encodeToJsonElement(ScreenEventPayload("android")),
                    source = UsageCollectorEngine.SOURCE_USAGE_STATS,
                    schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                    appVersion = "test"
                )
            )
        }

        // Evening screen activity before sleep at 02:48:51 IST
        addScreen("2026-12-08T22:10:00+05:30", "SCREEN_INTERACTIVE")
        addScreen("2026-12-09T00:05:00+05:30", "SCREEN_NON_INTERACTIVE")
        addScreen("2026-12-09T02:15:00+05:30", "SCREEN_INTERACTIVE")
        addScreen("2026-12-09T02:48:51+05:30", "SCREEN_NON_INTERACTIVE")

        // Uninterrupted sleep from 02:48:51 to 07:38:10 (4h 49m 19s),
        // followed by 18 morning awake bursts between 07:38:10 and 09:26:55 separated by 1-15m pauses.
        val burstDurationsMs = listOf(
            170_700L, 314_500L, 703_600L, 90_600L, 5_400L, 114_400L,
            52_200L, 429_400L, 289_100L, 33_300L, 2_400L, 8_000L,
            14_200L, 276_400L, 5_000L, 62_700L, 318_300L, 5_700L
        )
        val pauseDurationsMs = listOf(
            180_000L, 240_000L, 420_000L, 120_000L, 300_000L,
            180_000L, 600_000L, 240_000L, 90_000L, 60_000L,
            120_000L, 180_000L, 480_000L, 90_000L, 240_000L,
            300_000L, 90_000L
        )

        val expectedBedTs = parseEpoch("2026-12-09T02:48:51+05:30")
        val expectedWakeTs = parseEpoch("2026-12-09T07:38:10+05:30")

        var cursor = expectedWakeTs
        for (i in burstDurationsMs.indices) {
            val burstStart = cursor
            val burstEnd = burstStart + burstDurationsMs[i]
            screenEvents.add(
                EventEnvelope(
                    id = UUID.randomUUID().toString(),
                    tsUtc = burstStart,
                    tzOffsetMin = tzOffsetMin,
                    localDate = nightDate,
                    stream = EventStreams.SCREEN,
                    type = "SCREEN_INTERACTIVE",
                    payload = envelopeJson.encodeToJsonElement(ScreenEventPayload("android")),
                    source = UsageCollectorEngine.SOURCE_USAGE_STATS,
                    schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                    appVersion = "test"
                )
            )
            screenEvents.add(
                EventEnvelope(
                    id = UUID.randomUUID().toString(),
                    tsUtc = burstEnd,
                    tzOffsetMin = tzOffsetMin,
                    localDate = nightDate,
                    stream = EventStreams.SCREEN,
                    type = "SCREEN_NON_INTERACTIVE",
                    payload = envelopeJson.encodeToJsonElement(ScreenEventPayload("android")),
                    source = UsageCollectorEngine.SOURCE_USAGE_STATS,
                    schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
                    appVersion = "test"
                )
            )
            cursor = if (i < pauseDurationsMs.size) burstEnd + pauseDurationsMs[i] else burstEnd
        }

        val output = SleepEngine.estimate(
            SleepEngineInput(
                nightDate = nightDate,
                windowStartTs = windowStartTs,
                windowEndTs = windowEndTs,
                tzOffsetMinAtWindowStart = tzOffsetMin,
                screenEvents = screenEvents,
                appSessions = emptyList(),
                zoneId = zoneId
            )
        )

        assertFalse(output.vetoedByPowerOff)
        val primary = output.primaryNight
        assertNotNull(primary)
        assertEquals(expectedBedTs, primary!!.bedTs)
        assertEquals(expectedWakeTs, primary.wakeTs)
        assertEquals(0, primary.awakenings)
        assertTrue(
            "Expected confidence >= 0.70f for uninterrupted sleep, got ${primary.confidence}",
            primary.confidence >= 0.70f
        )
        assertTrue(output.naps.isEmpty())
    }

    @Test
    fun passiveKeyguardShownWithoutScreenInteractiveDoesNotSplitSleep() {
        val nightDate = "2026-12-09"
        val zoneId = "Asia/Kolkata"
        val tzOffsetMin = 330
        val (windowStartTs, windowEndTs) = SleepEngine.deriveNightWindow(nightDate, zoneId)

        fun screenEv(iso: String, type: String) = EventEnvelope(
            id = UUID.randomUUID().toString(),
            tsUtc = parseEpoch(iso),
            tzOffsetMin = tzOffsetMin,
            localDate = nightDate,
            stream = EventStreams.SCREEN,
            type = type,
            payload = envelopeJson.encodeToJsonElement(ScreenEventPayload("android")),
            source = UsageCollectorEngine.SOURCE_USAGE_STATS,
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = "test"
        )

        val output = SleepEngine.estimate(
            SleepEngineInput(
                nightDate = nightDate,
                windowStartTs = windowStartTs,
                windowEndTs = windowEndTs,
                tzOffsetMinAtWindowStart = tzOffsetMin,
                screenEvents = listOf(
                    screenEv("2026-12-08T21:00:00+05:30", "SCREEN_INTERACTIVE"),
                    screenEv("2026-12-08T23:30:00+05:30", "SCREEN_NON_INTERACTIVE"),
                    // Samsung One UI AOD / lockscreen keyguard pulses while screen stays off
                    screenEv("2026-12-09T02:15:00+05:30", "KEYGUARD_SHOWN"),
                    screenEv("2026-12-09T04:40:00+05:30", "KEYGUARD_SHOWN"),
                    screenEv("2026-12-09T07:00:00+05:30", "SCREEN_INTERACTIVE"),
                    screenEv("2026-12-09T07:30:00+05:30", "SCREEN_NON_INTERACTIVE")
                ),
                appSessions = emptyList(),
                zoneId = zoneId
            )
        )

        val primary = output.primaryNight
        assertNotNull(primary)
        assertEquals(parseEpoch("2026-12-08T23:30:00+05:30"), primary!!.bedTs)
        assertEquals(parseEpoch("2026-12-09T07:00:00+05:30"), primary.wakeTs)
        assertEquals(0, primary.awakenings)
    }

    private fun validateFixture(
        fixture: SleepReplayFixture,
        output: SleepEngineOutput
    ): String? {
        if (output.vetoedByPowerOff != fixture.expectVetoedByPowerOff) {
            return "expected vetoedByPowerOff=${fixture.expectVetoedByPowerOff}, got ${output.vetoedByPowerOff}"
        }
        if (output.naps.size != fixture.expectedNapCount) {
            return "expected napCount=${fixture.expectedNapCount}, got ${output.naps.size}"
        }
        if (fixture.expectedNapCount > 0 && fixture.expectedNapBed != null && fixture.expectedNapWake != null) {
            val nap = output.naps.first()
            val expNapBed = parseEpoch(fixture.expectedNapBed)
            val expNapWake = parseEpoch(fixture.expectedNapWake)
            if (nap.bedTs != expNapBed || nap.wakeTs != expNapWake) {
                return "expected nap [$expNapBed..$expNapWake], got [${nap.bedTs}..${nap.wakeTs}]"
            }
        }

        if (!fixture.expectPrimaryNight) {
            if (output.primaryNight != null) {
                return "expected primaryNight == null, got ${output.primaryNight}"
            }
            return null
        }

        val primary = output.primaryNight ?: return "expected primaryNight != null, got null"
        val expBed = parseEpoch(fixture.expectedBed!!)
        val expWake = parseEpoch(fixture.expectedWake!!)

        if (primary.bedTs != expBed) {
            return "expected bedTs=${fixture.expectedBed} ($expBed), got ${Instant.ofEpochMilli(primary.bedTs)} (${primary.bedTs})"
        }
        if (primary.wakeTs != expWake) {
            return "expected wakeTs=${fixture.expectedWake} ($expWake), got ${Instant.ofEpochMilli(primary.wakeTs)} (${primary.wakeTs})"
        }
        if (primary.awakenings != fixture.expectedAwakenings) {
            return "expected awakenings=${fixture.expectedAwakenings}, got ${primary.awakenings}"
        }
        if (primary.usedSleepApi != fixture.expectUsedSleepApi) {
            return "expected usedSleepApi=${fixture.expectUsedSleepApi}, got ${primary.usedSleepApi}"
        }
        if (primary.confidence < fixture.minConfidence || primary.confidence > fixture.maxConfidence) {
            return "expected confidence in [${fixture.minConfidence}, ${fixture.maxConfidence}], got ${primary.confidence}"
        }
        return null
    }

    private fun parseEpoch(iso: String): Long =
        OffsetDateTime.parse(iso).toInstant().toEpochMilli()

    private fun formatShort(epochMs: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(epochMs)
            .atZone(zone)
            .format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))

    private fun printReplayTable(rows: List<ReplaySummaryRow>) {
        println()
        println("=== Sleep Engine Replay Summary ===")
        println(
            String.format(
                "%-18s | %-28s | %-28s | %-32s | %s",
                "Fixture",
                "Expected Bed / Wake",
                "Produced Bed / Wake",
                "Confidence & Awakenings",
                "Status"
            )
        )
        println("-".repeat(122))
        for (row in rows) {
            println(
                String.format(
                    "%-18s | %-28s | %-28s | %-32s | %s",
                    row.fixture,
                    row.expectedWindow,
                    row.producedWindow,
                    row.confidenceAndAwakenings,
                    row.status
                )
            )
        }
        println()
    }
}
