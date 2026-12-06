package com.remotework.tracker.android

import com.remotework.tracker.MonthData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Values the 1.3.2 month scenarios compare with the desktop (MonthScenarios.kt / tests/test_month_scenarios_132.py),
 * at the screen level: room left of the quota, the monthly report summary and the break warning with seconds.
 * The desktop had to be fixed for the first two (it showed 48,65 and 16,95); these tests keep the app where it is.
 * Invented values.
 */
class ScenarioParityTest {
    private fun december(remoteSeconds: Long, max: Double = 65.6) =
        MonthData("Dezember", 2026, 40.0, 164.0, max, remoteSeconds / 3600.0, 119763 / 3600.0)

    @Test
    fun roomIsTheDifferenceOfTheShownValues() {
        assertEquals(48.64, remainingRemoteHours(december(61038)), 1e-9)      // 16,955 h shows 16,96
        assertEquals(48.65, remainingRemoteHours(december(61037)), 1e-9)
        assertEquals(0.0, remainingRemoteHours(december(236177)), 1e-9)       // 17 s above 65,60: still 65,60
        assertEquals(-0.01, remainingRemoteHours(december(236178)), 1e-9)     // 65,605 h shows 65,61
        assertEquals(61.33, remainingRemoteHours(december(36018, max = 71.34)), 1e-9)
    }

    @Test
    fun reportSummaryIsRoundedLikeTheScreens() {
        val de = ReportTexts.summary(december(61038), "de")
        assertTrue(de.toString(), "Ist Remote: 16,96h" in de && "Ist Arbeitszeit: 33,27h" in de && "Max Remote: 65,60h" in de)
        assertTrue("Ist Remote: 16,95h" in ReportTexts.summary(december(61037), "de"))
        assertTrue(ReportTexts.summary(december(61038), "en").any { it.endsWith("16.96h") })
    }

    @Test
    fun breakWarningWithSecondsIsLocalised() {
        val raw = "WARNUNG: Pause (0:29:59h) < gesetzl. Minimum (0.50h)!"
        assertEquals("WARNUNG: Pause (0:29:59h) < gesetzl. Minimum (0,50h)!", localizePauseWarning(raw, "de"))
        assertEquals("WARNING: break (0:29:59h) shorter than statutory minimum (0.50h)!", localizePauseWarning(raw, "en"))
    }
}
