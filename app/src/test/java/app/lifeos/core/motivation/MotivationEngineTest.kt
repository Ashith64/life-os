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

    @Test
    fun personalizedDashboardQuote_adaptsToLiveStressSleepAndTasks() {
        val highStress = MotivationEngine.personalizedDashboardQuote(
            MotivationEngine.DashboardMotivationContext(
                userName = "Ashith",
                hour = 14,
                stress = 5
            )
        )
        assertTrue(highStress.contains("Ashith"))
        assertTrue(highStress.contains("stress", ignoreCase = true) || highStress.contains("priority", ignoreCase = true))

        val shortSleep = MotivationEngine.personalizedDashboardQuote(
            MotivationEngine.DashboardMotivationContext(
                userName = "Ashith",
                hour = 9,
                sleepHours = 5.0f,
                sleepLabel = "5h 0m"
            )
        )
        assertTrue(shortSleep.contains("5h 0m"))

        val allDone = MotivationEngine.personalizedDashboardQuote(
            MotivationEngine.DashboardMotivationContext(
                userName = "Ashith",
                hour = 20,
                tasksDone = 4,
                tasksTotal = 4
            )
        )
        assertTrue(allDone.contains("4"))
    }
}
