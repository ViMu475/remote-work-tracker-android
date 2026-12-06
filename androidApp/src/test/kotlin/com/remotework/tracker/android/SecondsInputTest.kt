package com.remotework.tracker.android

import com.remotework.tracker.TimeExact
import com.remotework.tracker.WorkEntry
import com.remotework.tracker.WorkLocations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Release 1.3.2 in the app: input with seconds, the IZ marks and their texts. Invented values. */
class SecondsInputTest {

    private val day = "2030-03-05"

    private fun entry(id: String, start: String, end: String, pause: Double, location: String = WorkLocations.REMOTE, remoteSeconds: Long? = null): WorkEntry {
        val net = TimeExact.netSeconds(start, end, pause)
        val remote = when (location) { WorkLocations.OFFICE -> 0L; WorkLocations.MIXED -> remoteSeconds!!; else -> net }
        return WorkEntry(id, day, start, end, pause, TimeExact.hours(remote), TimeExact.hours(net), location = location)
    }

    @Test
    fun formFieldsAcceptSeconds() {
        assertTrue(isValidTime("08:06:17")); assertTrue(isValidTime(" 17:21:42 "))
        for (bad in listOf("24:00", "12:60", "12:00:60", "8:00", "٠٨:٠٠", "12:00:")) assertFalse(bad, isValidTime(bad))
        assertEquals(45.5, parsePauseOrNull("45:30")!!, 0.0)
        assertEquals(45.5, parsePauseOrNull("45,5")!!, 0.0)
        assertEquals(30.0, parsePauseOrNull("30")!!, 0.0)
        assertEquals(60.5, parsePauseOrNull("1:00:30")!!, 0.0)
        for (bad in listOf("", "NaN", "-5", "45:60", "45:", "abc")) assertNull(bad, parsePauseOrNull(bad))
        assertEquals(15318.0 / 3600, parseRemoteOrNull("4:15:18")!!, 0.0)
        assertEquals(4.25, parseRemoteOrNull("4,25")!!, 0.0)
        assertEquals(4.25, parseRemoteOrNull("4:15")!!, 0.0)
        for (bad in listOf("", "vier", "4:60", "-1", "4:15:60")) assertNull(bad, parseRemoteOrNull(bad))
    }

    @Test
    fun v1_markOfASingleEntry() {
        val e = entry("v1", "08:06:17", "17:21:42", 60.0)
        val de = izTexts(e, listOf(e), "de")
        assertEquals("8,26", de.value)
        assertEquals("8,26 IZ", de.mark)
        assertEquals("⏱ 8:15:25", de.exact)
        assertEquals("Industriezeit 8,26 kopieren", de.copyLabel)
        assertTrue(de.strong)
        assertNull(de.remote); assertNull(de.office)
        val en = izTexts(e, listOf(e), "en")
        assertEquals("8.26", en.value)
        assertEquals("8.26 dec", en.mark)
        assertEquals("Copy decimal hours 8.26", en.copyLabel)
        assertEquals("08:06:17 - 17:21:42 (Pause 60min)", timeLineText(e, "de"))
        assertEquals("08:06:17–17:21:42 (Break 60min)", timeLineText(e, "en", "–"))
    }

    @Test
    fun v2v3_dayMarkAndDashedFurtherEntry() {
        val v2 = entry("v2", "07:45:10", "12:00:40", 0.0)
        val v3 = entry("v3", "12:30:05", "16:19:52", 0.0, WorkLocations.OFFICE)
        val list = listOf(v3, v2)
        val first = izTexts(v2, list, "de")
        assertEquals("8,09 IZ Tag", first.mark)
        assertEquals("⏱ 8:05:17", first.exact)
        assertEquals("4,26" to "Remote-Anteil 4,26 kopieren", first.remote)
        assertEquals("3,83" to "Büro-Anteil 3,83 kopieren", first.office)
        val further = izTexts(v3, list, "de")
        assertEquals("3,83 IZ", further.mark)
        assertFalse(further.strong)
        assertEquals("⏱ 3:49:47", further.exact)
        assertNull(further.remote)
        assertEquals("8.09 dec day", izTexts(v2, list, "en").mark)
    }

    @Test
    fun v9_officePartInTheTexts() {
        val e = entry("v9", "08:00:00", "17:00:36", 30.0, WorkLocations.MIXED, 15318)
        val t = izTexts(e, listOf(e), "de")
        assertEquals("8,51", t.value)
        assertEquals("4,26", t.remote!!.first)
        assertEquals("4,25", t.office!!.first)
    }

    @Test
    fun v11_pauseWithSecondsShown() {
        val e = entry("p", "08:00", "16:30", 45.5)
        assertEquals("08:00 - 16:30 (Pause 45:30 min)", timeLineText(e, "de"))
        assertEquals("45:30 min", ReportTexts.pauseCell(45.5))
        assertEquals("30 min", ReportTexts.pauseCell(30.0))
        assertEquals("0 min", ReportTexts.pauseCell(0.0))
    }
}
