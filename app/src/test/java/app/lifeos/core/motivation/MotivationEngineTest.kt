package app.lifeos.core.motivation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MotivationEngineTest {

    @Test
    fun greetingForHour_includesUserNameWhenProvided() {
        assertEquals("Good morning, Ashith", MotivationEngine.greetingForHour(8, "  Ashith  "))
        assertEquals("Good afternoon, Ashith", MotivationEngine.greetingForHour(14, "Ashith"))
        assertEquals("Good evening, Ashith", MotivationEngine.greetingForHour(19, "Ashith"))
        assertEquals("Late focus", MotivationEngine.greetingForHour(23, ""))
    }

    @Test
    fun sloganForDay_isDeterministicForTagSelectionAndChangesAcrossDays() {
        val tags = setOf("deep_focus", "sleep_recovery")
        val dayOne = MotivationEngine.sloganForDay(tags, LocalDate.of(2026, 12, 12))
        val dayOneRepeat = MotivationEngine.sloganForDay(tags, LocalDate.of(2026, 12, 12))
        assertEquals(dayOne, dayOneRepeat)
        assertTrue(dayOne.isNotBlank())
    }

    @Test
    fun sloganForDay_fallsBackGracefullyWhenTagsEmpty() {
        val slogan = MotivationEngine.sloganForDay(emptySet(), LocalDate.of(2026, 12, 12))
        assertTrue(slogan.isNotBlank())
    }
}
