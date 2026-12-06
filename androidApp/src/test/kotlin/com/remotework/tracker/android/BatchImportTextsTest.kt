package com.remotework.tracker.android

import com.remotework.tracker.BatchAnalysis
import com.remotework.tracker.BatchImportResult
import com.remotework.tracker.BatchIssue
import com.remotework.tracker.BatchMonthResult
import com.remotework.tracker.BatchReport
import com.remotework.tracker.BatchSummary
import com.remotework.tracker.MonthData
import com.remotework.tracker.StatementBatch
import com.remotework.tracker.TrackerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Texts of the batch import and the import error texts in both languages (release 1.3.5, invented values). */
class BatchImportTextsTest {

    private val state = TrackerState("März", 2026, MonthData("März", 2026, 40.0, 0.0, 0.0, 0.0, 0.0), "Q1/2026")

    @Test
    fun theOwnEntryMessageIsTranslated() {
        val de = "Eigener Eintrag 08:00-16:30 weicht vom Nachweis 08:00-17:00 ab – bitte prüfen"
        assertEquals("Own entry 08:00-16:30 differs from the statement 08:00-17:00 – please check", localizeError(de, "en"))
        assertEquals(de, localizeError(de, "de"))
        val month = "2026-03-16: Eigener Eintrag 08:00-12:00, 13:00-14:00 weicht vom Nachweis 09:00-15:00 ab – Monat nicht übernommen, bitte prüfen"
        assertEquals("2026-03-16: Own entry 08:00-12:00, 13:00-14:00 differs from the statement 09:00-15:00 – month not taken over, please check",
            localizeError(month, "en"))
        assertEquals(month, localizeError(month, "de"))
    }

    @Test
    fun otherImportAndEntryErrorsAreTranslated() {
        val cases = mapOf(
            "2026-03-07: Arbeitszeitprotokollierung an Samstagen ist nur bei genehmigter Mehrarbeit erlaubt." to
                "2026-03-07: Logging working time on Saturdays is only allowed with approved overtime.",
            "Arbeitszeitprotokollierung an Sonntagen ist nicht zulässig." to "Logging working time on Sundays is not allowed.",
            "Arbeitszeitprotokollierung an einem Feiertag ist nicht zulässig." to "Logging working time on a public holiday is not allowed.",
            "Zeitüberlappung erkannt! 08:00-12:00 überschneidet sich." to "Time overlap! 08:00-12:00 overlaps.",
            "Ungültige Zeitangabe!" to "Invalid time!",
            "Ungültiges Datumsformat." to "Invalid date format.",
            "Remote-Stunden (9.5 h) > Netto (8.0 h)" to "Remote hours (9.5 h) > net (8.0 h)",
            "PDF Fehler: Datei zu groß" to "PDF error: file too large",
            "PDF Fehler: bad header" to "PDF error: bad header",
            "Keine Arbeitszeit-Einträge gefunden" to "No work time entries found",
        )
        for ((de, en) in cases) {
            assertEquals(en, localizeError(de, "en"))
            assertEquals(de, localizeError(de, "de").replace("9,5", "9.5").replace("8,0", "8.0"))
        }
        assertEquals("Remote-Stunden (9,5 h) > Netto (8,0 h)", localizeError("Remote-Stunden (9.5 h) > Netto (8.0 h)", "de"))
        // unknown texts stay as they are
        assertEquals("etwas anderes", localizeError("etwas anderes", "en"))
    }

    @Test
    fun everyCodeOfTheBatchHasATextInBothLanguages() {
        for (code in StatementBatch.ERRORS + StatementBatch.WARNINGS + StatementBatch.NEEDS_CONFIRMATION) {
            val de = batchCodeText(code, "de")
            val en = batchCodeText(code, "en")
            assertNotEquals(code, de)
            assertNotEquals(code, en)
            assertNotEquals("$code de/en", de, en)
        }
    }

    @Test
    fun anIssueNamesItsDayAndDetail() {
        assertEquals("11.07.2026: Buchung an Wochenende/Feiertag", batchIssueText(BatchIssue("non_working_day", "2026-07-11"), "de"))
        assertEquals("2026-07-11: booking on a weekend/holiday", batchIssueText(BatchIssue("non_working_day", "2026-07-11"), "en"))
        assertEquals("15.07.2026: mehr als 10 Stunden netto (10,75 h)", batchIssueText(BatchIssue("long_day", "2026-07-15", "10.75"), "de"))
        assertEquals("several files for the same month (b.pdf)", batchIssueText(BatchIssue("duplicate_month", detail = "b.pdf"), "en"))
        assertEquals("statement not readable", batchIssueText(BatchIssue("parse_failed", detail = "java.io.IOException"), "en"))
    }

    @Test
    fun theSummaryCountsFilesMonthsDaysErrorsAndWarnings() {
        val reports = listOf(
            BatchReport("a.pdf", 2026, 7, warnings = listOf(BatchIssue("long_day", "2026-07-15")), summary = BatchSummary(23, 25, 0, 0)),
            BatchReport("b.pdf", 2026, 9, summary = BatchSummary(11, 11, 0, 0)),
            BatchReport("c.pdf", errors = listOf(BatchIssue("parse_failed"))),
        )
        assertEquals("3 Dateien, 2 Monate, 34 Tage, 1 Fehler, 1 Warnungen", batchSummaryText(BatchAnalysis(reports), 3, "de"))
        assertEquals("3 files, 2 months, 34 days, 1 errors, 1 warnings", batchSummaryText(BatchAnalysis(reports), 3, "en"))
        assertEquals("Juli 2026", batchMonthText(reports[0], "de"))
        assertEquals("July 2026", batchMonthText(reports[0], "en"))
        assertEquals("Month unknown", batchMonthText(reports[2], "en"))
    }

    @Test
    fun theResultMessageNamesTheRejectedMonths() {
        val result = BatchImportResult(state, listOf(
            BatchMonthResult("2026-07", "a.pdf", true, listOf("long_day"), 25),
            BatchMonthResult("2026-08", "b.pdf", false, listOf("overlaps_existing")),
            BatchMonthResult("2026-09", "c.pdf", false, listOf(StatementBatch.NEEDS_CONFIRMATION, "has_manual_entries")),
        ))
        assertEquals("1 Monate importiert, 2 abgelehnt\n2026-08: Überschneidung mit einem eigenen Eintrag\n" +
            "2026-09: Bestätigung nötig, eigene Einträge des Monats bleiben erhalten", batchImportMessage(result, "de"))
        assertEquals("1 months imported, 2 rejected\n2026-08: overlaps an own entry\n2026-09: confirmation needed, own entries of the month stay",
            batchImportMessage(result, "en"))
        val all = BatchImportResult(state, listOf(BatchMonthResult("2026-07", "a.pdf", true, emptyList(), 25)))
        assertEquals("1 months imported", batchImportMessage(all, "en"))
        assertFalse(batchImportMessage(all, "de").contains("abgelehnt"))
        assertEquals("At most 120 months at once", batchImportMessage(BatchImportResult(state, emptyList(), StatementBatch.TOO_MANY_MONTHS), "en"))
    }

    @Test
    fun theMenuOffersTheBatchImport() {
        val source = java.io.File("src/main/kotlin/com/remotework/tracker/android/MainActivity.kt").readText()
        assertTrue(source.contains("ActivityResultContracts.OpenMultipleDocuments()"))
        assertTrue(source.contains("\"menu_pdf_batch_import\""))
        assertEquals("Mehrere Nachweise importieren", t("pdf_batch_import", "de"))
        assertEquals("Import several statements", t("pdf_batch_import", "en"))
    }
}
