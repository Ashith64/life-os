package app.lifeos.ui.components

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object LifeOsFormatters {
    private val US_DATE_FORMAT = DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.US)
    private val AMPM_TIME_FORMAT = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val AMPM_DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("MM/dd • h:mm a", Locale.US)

    /**
     * Converts ISO `yyyy-MM-dd` (or `yyyy-MM` for monthly buckets) to `MM/dd/yyyy` (or `MM/yyyy`).
     */
    fun formatDisplayDate(rawDate: String): String {
        if (rawDate.isBlank()) return ""
        return runCatching {
            if (rawDate.length == 7) {
                val parts = rawDate.split("-")
                "${parts[1]}/${parts[0]}"
            } else {
                LocalDate.parse(rawDate).format(US_DATE_FORMAT)
            }
        }.getOrDefault(rawDate)
    }

    fun formatDisplayDateRange(startIso: String, endIso: String): String {
        if (startIso.isBlank() && endIso.isBlank()) return ""
        return "${formatDisplayDate(startIso)} – ${formatDisplayDate(endIso)}"
    }

    fun formatAmPmTime(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
        if (epochMs <= 0L) return "—"
        return Instant.ofEpochMilli(epochMs).atZone(zoneId).format(AMPM_TIME_FORMAT)
    }

    fun formatAmPmDateTime(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
        if (epochMs <= 0L) return "—"
        return Instant.ofEpochMilli(epochMs).atZone(zoneId).format(AMPM_DATE_TIME_FORMAT)
    }
}
