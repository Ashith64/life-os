package app.lifeos.core.sleep

import app.lifeos.core.db.entity.SleepNightEntity
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.rollups.DailyRollupEngine
import app.lifeos.core.rollups.DailyRollupMetrics
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SleepRefinementAndRollupTest {

    private val json = EventEnvelope.DefaultJson
    private val localDate = "2026-12-09"
    private val bedTs = Instant.parse("2026-12-08T17:30:00Z").toEpochMilli() // 23:00 IST
    private val wakeTs = Instant.parse("2026-12-09T01:30:00Z").toEpochMilli() // 07:00 IST
    private val napBedTs = Instant.parse("2026-12-09T08:30:00Z").toEpochMilli() // 14:00 IST
    private val napWakeTs = Instant.parse("2026-12-09T09:15:00Z").toEpochMilli() // 14:45 IST

    @Test
    fun refinementPolicy_allowsNullOrUnverifiedAuto_andProtectsVerifiedOrEdited() {
        assertTrue(SleepRefinementPolicy.canRefineNight(null))

        val unverifiedAuto = SleepNightEntity(
            id = 1L,
            nightDate = localDate,
            bedTs = bedTs,
            wakeTs = wakeTs,
            source = SleepRefinementPolicy.SOURCE_AUTO,
            confidence = 0.72f,
            verified = false,
            awakenings = 1,
            nap = false,
            engineVersion = SleepEngine.ENGINE_VERSION
        )
        assertTrue(SleepRefinementPolicy.canRefineNight(unverifiedAuto))

        val verifiedAuto = unverifiedAuto.copy(verified = true)
        assertFalse(SleepRefinementPolicy.canRefineNight(verifiedAuto))

        val editedUnverified = unverifiedAuto.copy(source = SleepRefinementPolicy.SOURCE_EDITED)
        assertFalse(SleepRefinementPolicy.canRefineNight(editedUnverified))

        val editedVerified = unverifiedAuto.copy(
            source = SleepRefinementPolicy.SOURCE_EDITED,
            verified = true
        )
        assertFalse(SleepRefinementPolicy.canRefineNight(editedVerified))
    }

    @Test
    fun daySleepDocument_serializesPrimaryNightBeforeNapsWithSchemaVersion() {
        val nap = SleepNightEntity(
            id = 2L,
            nightDate = localDate,
            bedTs = napBedTs,
            wakeTs = napWakeTs,
            source = SleepRefinementPolicy.SOURCE_AUTO,
            confidence = 0.60f,
            verified = false,
            awakenings = 0,
            nap = true,
            engineVersion = SleepEngine.ENGINE_VERSION
        )
        val primary = SleepNightEntity(
            id = 1L,
            nightDate = localDate,
            bedTs = bedTs,
            wakeTs = wakeTs,
            source = SleepRefinementPolicy.SOURCE_AUTO,
            confidence = 0.90f,
            verified = true,
            awakenings = 1,
            nap = false,
            engineVersion = SleepEngine.ENGINE_VERSION,
            quality = 4
        )

        val doc = DaySleepDocument.fromEntities(localDate, listOf(nap, primary))
        val encoded = json.encodeToString(doc)
        val decoded = json.decodeFromString<DaySleepDocument>(encoded)

        assertEquals(EventEnvelope.CURRENT_SCHEMA_VERSION, decoded.schemaVersion)
        assertEquals(localDate, decoded.localDate)
        assertEquals(2, decoded.nights.size)
        assertFalse(decoded.nights[0].nap)
        assertEquals(8 * 3_600_000L, decoded.nights[0].durationMs)
        assertEquals(4, decoded.nights[0].quality)
        assertTrue(decoded.nights[1].nap)
        assertEquals(45 * 60_000L, decoded.nights[1].durationMs)
        assertNull(decoded.nights[1].quality)
    }

    @Test
    fun dailyRollupEngine_populatesPrimaryNightSleepFieldsAndIgnoresNapsForPrimary() {
        val primary = SleepNightEntity(
            id = 10L,
            nightDate = localDate,
            bedTs = bedTs,
            wakeTs = wakeTs,
            source = SleepRefinementPolicy.SOURCE_EDITED,
            confidence = 1.0f,
            verified = true,
            awakenings = 0,
            nap = false,
            engineVersion = SleepEngine.ENGINE_VERSION,
            quality = 5
        )
        val nap = SleepNightEntity(
            id = 11L,
            nightDate = localDate,
            bedTs = napBedTs,
            wakeTs = napWakeTs,
            source = SleepRefinementPolicy.SOURCE_AUTO,
            confidence = 0.60f,
            verified = false,
            awakenings = 0,
            nap = true,
            engineVersion = SleepEngine.ENGINE_VERSION
        )

        val rollup = DailyRollupEngine.compute(
            localDate = localDate,
            events = emptyList(),
            tasks = emptyList(),
            computedAtUtc = wakeTs + 60_000L,
            sleepNights = listOf(nap, primary)
        )

        assertEquals(DailyRollupMetrics.CURRENT_ROLLUP_VERSION, rollup.rollupVersion)
        assertEquals(bedTs, rollup.sleepBedTs)
        assertEquals(wakeTs, rollup.sleepWakeTs)
        assertEquals(8 * 3_600_000L, rollup.sleepDurationMs)
        assertEquals(1.0f, rollup.sleepConfidence)
        assertEquals(true, rollup.sleepVerified)
        assertEquals(5, rollup.sleepQuality)

        val napOnlyRollup = DailyRollupEngine.compute(
            localDate = localDate,
            events = emptyList(),
            tasks = emptyList(),
            computedAtUtc = wakeTs + 60_000L,
            sleepNights = listOf(nap)
        )
        assertNull(napOnlyRollup.sleepBedTs)
        assertNull(napOnlyRollup.sleepWakeTs)
        assertNull(napOnlyRollup.sleepDurationMs)
    }
}
