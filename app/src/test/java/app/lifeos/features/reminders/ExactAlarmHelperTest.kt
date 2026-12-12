package app.lifeos.features.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ExactAlarmHelperTest {

    @Test
    fun computeNextTriggerMillis_rollsOverPastTimesToTomorrow() {
        val zone = ZoneId.of("Asia/Kolkata")
        val now = ZonedDateTime.of(2026, 12, 13, 9, 30, 0, 0, zone)

        val sameDayTrigger = ExactAlarmHelper.computeNextTriggerMillis(
            hour24 = 21,
            minute = 15,
            forceNextDay = false,
            now = now
        )
        val expectedSameDay = ZonedDateTime.of(2026, 12, 13, 21, 15, 0, 0, zone)
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedSameDay, sameDayTrigger)

        val nextDayTrigger = ExactAlarmHelper.computeNextTriggerMillis(
            hour24 = 8,
            minute = 0,
            forceNextDay = false,
            now = now
        )
        val expectedNextDay = ZonedDateTime.of(2026, 12, 14, 8, 0, 0, 0, zone)
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedNextDay, nextDayTrigger)
        assertTrue(nextDayTrigger > now.toInstant().toEpochMilli())
    }
}
