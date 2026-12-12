package app.lifeos.core.prefs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserPreferencesTest {

    @Test
    fun defaults_matchMidnightResetSpec() {
        val prefs = UserPreferences()

        assertEquals(0, prefs.dayCutoffHour)
        assertEquals("00:00", prefs.formattedCutoffHour)
        assertEquals(ThemeMode.SYSTEM, prefs.themeMode)
        assertTrue(prefs.amoledDark)
        assertFalse(prefs.appLockEnabled)
        assertFalse(prefs.onboardingCompleted)
    }

    @Test
    fun clampCutoffHour_clampsOutOfRangeValues() {
        assertEquals(0, UserPreferences.clampCutoffHour(-5))
        assertEquals(0, UserPreferences.clampCutoffHour(0))
        assertEquals(4, UserPreferences.clampCutoffHour(4))
        assertEquals(23, UserPreferences.clampCutoffHour(23))
        assertEquals(23, UserPreferences.clampCutoffHour(24))
        assertEquals(23, UserPreferences.clampCutoffHour(99))
    }

    @Test
    fun formatCutoffHour_padsSingleDigits() {
        assertEquals("00:00", UserPreferences.formatCutoffHour(0))
        assertEquals("04:00", UserPreferences.formatCutoffHour(4))
        assertEquals("12:00", UserPreferences.formatCutoffHour(12))
        assertEquals("23:00", UserPreferences.formatCutoffHour(23))
    }

    @Test
    fun themeModeFromStoredName_fallsBackToSystem() {
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromStoredName("LIGHT"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromStoredName("DARK"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStoredName("SYSTEM"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStoredName(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStoredName("UNKNOWN"))
    }
}
