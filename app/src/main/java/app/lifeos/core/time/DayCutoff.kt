package app.lifeos.core.time

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

object DayCutoff {

    const val DEFAULT_CUTOFF_HOUR = 4

    /**
     * Derives the logical `local_date` (`yyyy-MM-dd`) for a UTC timestamp and timezone offset,
     * shifting timestamps before [cutoffHour] (local time) back to the previous calendar day.
     */
    fun deriveLocalDate(
        tsUtcMillis: Long,
        tzOffsetMin: Int,
        cutoffHour: Int = DEFAULT_CUTOFF_HOUR
    ): String {
        require(cutoffHour in 0..23) {
            "cutoffHour must be in 0..23, was $cutoffHour"
        }
        val offset = ZoneOffset.ofTotalSeconds(tzOffsetMin * 60)
        val localDateTime = Instant.ofEpochMilli(tsUtcMillis)
            .atOffset(offset)
            .toLocalDateTime()

        val logicalDate = if (localDateTime.hour < cutoffHour) {
            localDateTime.toLocalDate().minusDays(1)
        } else {
            localDateTime.toLocalDate()
        }

        return logicalDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
    }
}
