package com.remotework.tracker.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Light/dark follows the system by default; a stored choice (or darkMode = true of older data) overrides it. */
class ThemeModesTest {

    @Test
    fun withoutAChoiceTheSystemDecides() {
        assertEquals(ThemeModes.SYSTEM, ThemeModes.of(null, darkMode = false))
        assertTrue(ThemeModes.isDark(null, darkMode = false, systemDark = true))
        assertFalse(ThemeModes.isDark(null, darkMode = false, systemDark = false))
    }

    @Test
    fun olderDataWithDarkModeOnStaysDark() {
        assertEquals(ThemeModes.DARK, ThemeModes.of(null, darkMode = true))
        assertTrue(ThemeModes.isDark(null, darkMode = true, systemDark = false))
    }

    @Test
    fun anExplicitChoiceWinsAndUnknownValuesFallBack() {
        assertFalse(ThemeModes.isDark(ThemeModes.LIGHT, darkMode = true, systemDark = true))
        assertTrue(ThemeModes.isDark(ThemeModes.DARK, darkMode = false, systemDark = false))
        assertTrue(ThemeModes.isDark(ThemeModes.SYSTEM, darkMode = true, systemDark = true))
        assertFalse(ThemeModes.isDark(ThemeModes.SYSTEM, darkMode = true, systemDark = false))
        assertEquals(ThemeModes.SYSTEM, ThemeModes.of("purple", darkMode = false))
    }
}
