package com.remotework.tracker.android

import com.remotework.tracker.MonthData
import com.remotework.tracker.StatementImportResult
import com.remotework.tracker.TrackerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The message after importing a statement (invented values). */
class StatementImportMessageTest {

    private val state = TrackerState("März", 2026, MonthData("März", 2026, 40.0, 0.0, 0.0, 0.0, 0.0), "Q1/2026")

    private fun result(imported: Int, remote: Int, errors: List<String> = emptyList(), corrected: Int = 0, confirmed: Int = 0) =
        StatementImportResult(state, imported, remote, errors, corrected, confirmed)

    @Test
    fun confirmedOwnEntriesAreNamedInGerman() {
        assertEquals("4 Einträge importiert (2 Remote), 2 eigene Einträge bestätigt",
            statementImportMessage(result(4, 2, corrected = 2, confirmed = 2), "de"))
    }

    @Test
    fun confirmedOwnEntriesAreNamedInEnglish() {
        assertEquals("4 Entries imported (2 Remote), 2 own entries confirmed",
            statementImportMessage(result(4, 2, confirmed = 2), "en"))
    }

    @Test
    fun withoutConfirmedEntriesTheMessageStaysAsBefore() {
        val msg = statementImportMessage(result(3, 1), "de")
        assertEquals("3 Einträge importiert (1 Remote)", msg)
        assertFalse(msg.contains("bestätigt"))
    }

    @Test
    fun errorsFollowTheCounts() {
        val error = "2026-03-11: Eigener Eintrag 08:00-12:00 weicht vom Nachweis 08:00-17:00 ab – bitte prüfen"
        assertEquals("3 Einträge importiert (3 Remote), 1 eigene Einträge bestätigt, 1 Fehler\n$error",
            statementImportMessage(result(3, 3, listOf(error), confirmed = 1), "de"))
    }

    private val clash = "2026-03-16: Eigener Eintrag 08:00-12:00 weicht vom Nachweis 09:00-15:00 ab – Monat nicht übernommen, bitte prüfen"

    @Test
    fun aRejectedMonthIsNamedInGerman() {
        assertEquals("Monat nicht übernommen: eigene Einträge weichen vom Nachweis ab (1 Fehler)\n$clash",
            statementImportMessage(StatementImportResult(state, 0, 0, listOf(clash), rejected = true), "de"))
    }

    @Test
    fun aRejectedMonthIsNamedInEnglish() {
        // 1.3.5: the day text is in English too (it was German before)
        val clashEn = "2026-03-16: Own entry 08:00-12:00 differs from the statement 09:00-15:00 – month not taken over, please check"
        assertEquals("Month not taken over: own entries differ from the statement (1 Errors)\n$clashEn",
            statementImportMessage(StatementImportResult(state, 0, 0, listOf(clash), rejected = true), "en"))
    }

    @Test
    fun anOwnEntryThatDiffersIsNamedInEnglish() {
        val error = "2026-03-11: Eigener Eintrag 08:00-12:00 weicht vom Nachweis 08:00-17:00 ab – bitte prüfen"
        assertEquals("3 Entries imported (3 Remote), 1 Errors\n2026-03-11: Own entry 08:00-12:00 differs from the statement 08:00-17:00 – please check",
            statementImportMessage(result(3, 3, listOf(error)), "en"))
    }

    @Test
    fun aRejectedMonthShowsAtMostThreeDays() {
        val errors = (16..20).map { "2026-03-$it: x" }
        val msg = statementImportMessage(StatementImportResult(state, 0, 0, errors, rejected = true), "de")
        assertEquals(listOf("2026-03-16: x", "2026-03-17: x", "2026-03-18: x", "…"), msg.lines().drop(1))
        assertFalse(msg.contains("importiert"))
    }
}
