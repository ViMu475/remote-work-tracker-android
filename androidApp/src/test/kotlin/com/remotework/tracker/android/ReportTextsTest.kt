package com.remotework.tracker.android

import com.remotework.tracker.MonthData
import com.remotework.tracker.WorkEntry
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse

/** The monthly report follows the app language (fictional values only). */
class ReportTextsTest {
    private val month = MonthData(monat = "März", jahr = 2030, individuelleQuote = 40.0, sollStundenGesamt = 160.0,
        maxRemoteStunden = 64.0, istRemoteStundenLaufend = 24.25, istArbeitszeitLaufend = 82.5)
    private val entry = WorkEntry(id = "1", datum = "2030-03-04", startTime = "08:00", endTime = "16:45", pauseMinutes = 30.0,
        remoteStundenHeute = 8.25, totalStundenHeute = 8.25)

    @Test
    fun germanReport() {
        assertEquals("Monatsbericht März 2030", ReportTexts.title(month, "de"))
        assertEquals("Ist Remote: 24,25h", ReportTexts.summary(month, "de")[2])
        assertEquals(listOf("04.03.2030", "08:00", "16:45", "30 min", "8,25h", "8,25h"), ReportTexts.row(entry, "de"))
        assertEquals("Monatsbericht_März_2030.pdf", ReportTexts.fileName(month, "de"))
    }

    @Test
    fun englishReport() {
        assertEquals("Monthly report March 2030", ReportTexts.title(month, "en"))
        assertEquals("Actual remote: 24.25h", ReportTexts.summary(month, "en")[2])
        assertEquals(listOf("Date", "Start", "End", "Break", "Remote", "Total"), ReportTexts.header("en"))
        assertEquals(listOf("04/03/2030", "08:00", "16:45", "30 min", "8.25h", "8.25h"), ReportTexts.row(entry, "en"))
        assertEquals("Monthly_report_March_2030.pdf", ReportTexts.fileName(month, "en"))
        assertFalse(ReportTexts.summary(month, "en").any { it.contains(",") })
    }
}
