package com.remotework.tracker

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Release 1.3.3: fixes after the review of 1.3.2 (same rules as the desktop app, invented values).
 *
 * - Opening an entry and saving it unchanged keeps break and remote hours, also when they are no whole number of
 *   seconds (typed earlier as "45,123" min or "4,123456" h).
 * - One rule for typed numbers on all platforms: digits with at most one '.' or ',' (".5" allowed; "1e1", "+5", "5." not).
 * - Stored clock times: minutes and seconds 00-59 ("16:00:75" is no time, like on the desktop).
 */
class Release133Test {

    private val day = "2030-03-05"

    private fun near(expected: Double, actual: Double?) {
        assertNotNull(actual)
        assertEquals(expected, actual, 1e-9)
    }

    // ---- edit and save unchanged ----

    @Test
    fun aBreakSurvivesSavingUnchanged() {
        for (minutes in listOf(45.123, 30.0, 45.5, 1799.0 / 60, 0.0, 0.001, 0.0001, 90.25, 7.0 / 3)) {
            val text = IndustrialTime.pauseFieldText(minutes)
            near(minutes, IndustrialTime.parsePauseMinutes(text))
        }
    }

    @Test
    fun remoteHoursSurviveSavingUnchanged() {
        for (h in listOf(4.123456, 4.25, 15318.0 / 3600, 0.0001, 0.00001, 7.0 / 3, 8.0, 0.5, 15000.0 / 3600)) {
            val text = IndustrialTime.remoteFieldText(h)
            near(h, IndustrialTime.parseRemoteHours(text))
        }
    }

    @Test
    fun theFieldsShowExactValuesAsStored() {
        assertEquals("45.123", IndustrialTime.pauseFieldText(45.123))
        assertEquals("45:30", IndustrialTime.pauseFieldText(45.5))
        assertEquals("30", IndustrialTime.pauseFieldText(30.0))
        assertEquals("4.123456", IndustrialTime.remoteFieldText(4.123456))
        assertEquals("4.25", IndustrialTime.remoteFieldText(4.25))
        assertEquals("4:15:18", IndustrialTime.remoteFieldText(15318.0 / 3600))
        assertEquals("0.0001", IndustrialTime.remoteFieldText(0.0001))
    }

    @Test
    fun plainDecimalNeverUsesAnExponent() {
        assertEquals("0.0001", IndustrialTime.plainDecimal(1.0E-4))
        assertEquals("0.00012345", IndustrialTime.plainDecimal(1.2345E-4))
        assertEquals("12345678.5", IndustrialTime.plainDecimal(1.23456785E7))
        assertEquals("100000000", IndustrialTime.plainDecimal(1.0E8))
        assertEquals("45.123", IndustrialTime.plainDecimal(45.123))
        assertEquals("-0.0001", IndustrialTime.plainDecimal(-1.0E-4))
        assertEquals("8", IndustrialTime.plainDecimal(8.0))
    }

    @Test
    fun savingUnchangedKeepsTheNetTime() {
        // break 45,123 min on 08:00-16:30: the net seconds stay the same after a round trip through the edit field
        val pause = IndustrialTime.parsePauseMinutes("45,123")!!
        val again = IndustrialTime.parsePauseMinutes(IndustrialTime.pauseFieldText(pause))!!
        assertEquals(TimeExact.netSeconds("08:00", "16:30", pause), TimeExact.netSeconds("08:00", "16:30", again))
        assertEquals(pause, again)
    }

    // ---- one number rule ----

    private val valid = listOf("45", "45,5", "45.5", ".5", ",5", " 45 ", "0")
    private val invalid = listOf("1e1", "1_0", "+5", "-5", "5.", "5,", "inf", "NaN", "٤٥", "４５", "1,5,0", "1.5.0",
        "4,5.0", "", " ", ".", "abc")

    @Test
    fun typedNumbersFollowOneRule() {
        for (v in valid) {
            assertNotNull(IndustrialTime.parsePauseMinutes(v), v)
            assertNotNull(IndustrialTime.parseRemoteHours(v), v)
        }
        for (v in invalid) {
            assertNull(IndustrialTime.parsePauseMinutes(v), v)
            assertNull(IndustrialTime.parseRemoteHours(v), v)
        }
        near(0.5, IndustrialTime.parsePauseMinutes(".5"))
        near(0.5, IndustrialTime.parseRemoteHours(",5"))
    }

    // ---- stored clock times ----

    @Test
    fun clockTimesNeedMinutesAndSecondsBelowSixty() {
        for (bad in listOf("16:00:75", "16:75", "16:60", "16:00:60", "16:5", "16:00:5", "16:005", "16:00:000")) {
            assertNull(TimeExact.clockSeconds(bad), bad)
        }
        assertEquals(57600L + 59, TimeExact.clockSeconds("16:00:59"))
        assertEquals(8 * 3600L, TimeExact.clockSeconds("8:00"))          // older data: one-digit hour still read
        assertEquals(8 * 3600L, TimeExact.clockSeconds("08:00"))
    }

    @Test
    fun anInvalidStoredTimeFallsBackToTheStoredHours() {
        // like the desktop (entry_net_seconds): no exact time without a valid end -> the stored hours count
        val e = WorkEntry("a", day, "08:00", "16:00:75", 30.0, 7.5, 7.5)
        assertEquals(27000L, TimeExact.entryNetSeconds(e))
        val ok = WorkEntry("b", day, "08:00", "16:00:15", 30.0, 7.5, 7.5)
        assertEquals(27015L, TimeExact.entryNetSeconds(ok))
    }
}
