package app.lifeos.core.time

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class DayCutoffTest {

    // IST = UTC+05:30 = +330 minutes
    private val istOffsetMin = 330

    @Test
    fun defaultCutoffIsMidnight_before0000_mapsToPreviousDate() {
        // 2026-12-08 23:59:59 IST == 2026-12-08T18:29:59Z
        val ts = Instant.parse("2026-12-08T18:29:59Z").toEpochMilli()

        val localDate = DayCutoff.deriveLocalDate(ts, istOffsetMin)

        assertEquals("2026-12-08", localDate)
    }

    @Test
    fun defaultCutoffIsMidnight_at0000_mapsToCurrentDate() {
        // 2026-12-09 00:00:00 IST == 2026-12-08T18:30:00Z
        val ts = Instant.parse("2026-12-08T18:30:00Z").toEpochMilli()

        val localDate = DayCutoff.deriveLocalDate(ts, istOffsetMin)

        assertEquals("2026-12-09", localDate)
    }

    @Test
    fun cutoffHourZero_behavesAsStandardMidnight() {
        // 2026-12-09 00:00:00 UTC
        val ts = Instant.parse("2026-12-09T00:00:00Z").toEpochMilli()

        assertEquals("2026-12-09", DayCutoff.deriveLocalDate(ts, tzOffsetMin = 0, cutoffHour = 0))
    }

    @Test
    fun negativeTimezoneOffset_crossesYearBoundaryCorrectly() {
        // UTC-05:00 = -300 min. 2027-01-01 02:30:00 EST == 2027-01-01T07:30:00Z
        val ts = Instant.parse("2027-01-01T07:30:00Z").toEpochMilli()

        val localDate = DayCutoff.deriveLocalDate(ts, tzOffsetMin = -300, cutoffHour = 4)

        assertEquals("2026-12-31", localDate)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidCutoffHourNegative_throws() {
        DayCutoff.deriveLocalDate(0L, 0, cutoffHour = -1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidCutoffHour24_throws() {
        DayCutoff.deriveLocalDate(0L, 0, cutoffHour = 24)
    }
}
