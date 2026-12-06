package com.remotework.tracker

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Regression of the 1.3.2 month scenarios (MonthScenarios.kt): a break with seconds was reported as
 * "Pause (0.50h) < gesetzl. Minimum (0.50h)" (29:59 rounded to 0.50 h). A break with seconds is now shown as h:mm:ss;
 * breaks in whole minutes keep the old text. The same as the desktop (tests/test_scenario_fixes_132.py). Invented values.
 */
class BreakWarningSecondsTest {
    private fun warning(start: String, end: String, pause: String) =
        TrackerCalculations.calculateNetHours(start, end, IndustrialTime.parsePauseMinutes(pause)!!).pauseWarning

    @Test
    fun breakWithSecondsIsShownToTheSecond() {
        assertEquals("WARNUNG: Pause (0:29:59h) < gesetzl. Minimum (0.50h)!", warning("08:00:00", "14:00:01", "29:59"))
        assertEquals("WARNUNG: Pause (0:44:59h) < gesetzl. Minimum (0.75h)!", warning("07:00:00", "16:00:01", "44:59"))
        assertEquals("WARNUNG: Pause (0:30:30h) < gesetzl. Minimum (0.75h)!", warning("07:00:00", "16:00:00", "30:30"))
        assertEquals("WARNUNG: Pause (0:30:30h) < gesetzl. Minimum (0.75h)!", warning("07:00:00", "16:00:00", "30,5"))
    }

    @Test
    fun wholeMinutesKeepTheOldText() {
        assertEquals("WARNUNG: Pause (0.00h) < gesetzl. Minimum (0.50h)!", warning("08:00", "14:00", "0"))
        assertEquals("WARNUNG: Pause (0.48h) < gesetzl. Minimum (0.50h)!", warning("08:00", "14:00", "29"))
        assertEquals("WARNUNG: Pause (0.50h) < gesetzl. Minimum (0.75h)!", warning("07:00", "16:00", "30:00"))
    }

    @Test
    fun noWarningAtTheEdges() {
        assertNull(warning("08:00:00", "14:00:01", "30:00"))
        assertNull(warning("08:00:00", "13:59:59", "0"))
        assertNull(warning("07:00:00", "15:59:59", "30"))
        assertNull(warning("07:00:00", "16:00:01", "45:00"))
    }
}
