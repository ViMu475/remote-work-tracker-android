package com.remotework.tracker

import android.content.Context
import android.content.SharedPreferences
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The statement check in the state: stored per statement month on import, recomputed by a newer statement,
 * acknowledgements, auto-acknowledging by editing, reset and loading older data. Invented round values (October 2030).
 */
class StatementCheckRepositoryTest {

    private val store = mutableMapOf<String, String>()

    private fun newRepository(): TrackerRepository {
        val editor = mock(SharedPreferences.Editor::class.java)
        `when`(editor.putString(any(), any())).thenAnswer { store[it.arguments[0] as String] = it.arguments[1] as String; editor }
        `when`(editor.remove(any())).thenAnswer { store.remove(it.arguments[0] as String); editor }
        val prefs = mock(SharedPreferences::class.java)
        `when`(prefs.getString(any(), any())).thenAnswer { store[it.arguments[0] as String] }
        `when`(prefs.edit()).thenReturn(editor)
        val context = mock(Context::class.java)
        `when`(context.getSharedPreferences(any(), anyInt())).thenReturn(prefs)
        return TrackerRepository(LocalStorage(context))
    }

    private val repo = newRepository()

    private fun empty() = repo.recalculateMonthlyTotals(
        TrackerState(
            aktuellerMonat = "Oktober", aktuellesJahr = 2030,
            currentMonthData = MonthData("Oktober", 2030, 40.0, 0.0, 0.0, 0.0, 0.0),
            currentQuartal = "Q4/2030"
        )
    )

    private fun statement(vararg lines: String, messages: List<String> = emptyList()): String =
        "Time Statement\nfrom 01.10.2030 to 31.10.2030\n" + lines.joinToString("\n") +
            "\n\nMonthly Overview for Key Date 31.10.2030\n" +
            if (messages.isEmpty()) "" else "Messages\n" + messages.joinToString("\n") + "\n"

    private fun full(dd: String, wd: String) =
        "$dd $wd    Time Postings : At work    08:00   17:00    9,00    8,00    8,50    0,50    0,00 ZA01"

    private fun startOnly(dd: String, wd: String) =
        "$dd $wd    Time Postings : At work    08:00      :     0,00    8,00    8,00    8,00-   0,00 ZA01"

    private fun noBooking(dd: String, wd: String) = "$dd $wd       0,00    8,00    0,00    8,00-   0,00 ZA01"

    private fun import(state: TrackerState, text: String): StatementImportResult {
        val entries = SapTimeStatementParser.parse(text)
        return repo.importStatement(state, entries, null, MonthRef(2030, 10), SapTimeStatementParser.parseDetails(text))
    }

    // an older statement: the 8th has only a clock-in, the 9th nothing, a system message on the 10th
    private val older = statement(
        full("07", "MO"), startOnly("08", "TU"), noBooking("09", "WE"), full("10", "TH"),
        messages = listOf("10.10.2030   Pair automatically delimited   Note")
    )

    @Test
    fun importReturnsAndStoresTheFindingsOfTheStatementMonth() {
        val result = import(empty(), older)
        assertEquals(listOf("2030-10-08|INCOMPLETE_BOOKING", "2030-10-09|NO_BOOKING", "2030-10-10|AUTO_DELIMITED"), result.findings.map { it.key })
        val check = assertNotNull(result.state.statementChecks["2030-10"])
        assertEquals(result.findings, check.findings)
        assertEquals("2030-10-31", check.keyDate)
        assertTrue(check.acknowledged.isEmpty())
        // red days only warn: the complete bookings are imported
        assertEquals(2, result.imported)
    }

    @Test
    fun importWithoutDetailsKeepsTheOldBehaviour() {
        val result = repo.importStatement(empty(), SapTimeStatementParser.parse(older), null)
        assertTrue(result.findings.isEmpty())
        assertTrue(result.state.statementChecks.isEmpty())
    }

    @Test
    fun acknowledgingTurnsAFindingGreyAndCanBeTakenBack() {
        val s = import(empty(), older).state
        val acked = repo.acknowledgeFinding(s, "2030-10-09", StatementCheck.NO_BOOKING)
        assertEquals(setOf("2030-10-09|NO_BOOKING"), acked.statementChecks.getValue("2030-10").acknowledged)
        assertEquals(2, repo.openFindings(acked, 2030, 10).size)
        val back = repo.unacknowledgeFinding(acked, "2030-10-09", StatementCheck.NO_BOOKING)
        assertTrue(back.statementChecks.getValue("2030-10").acknowledged.isEmpty())
        // an unknown finding changes nothing
        assertEquals(s, repo.acknowledgeFinding(s, "2030-10-15", StatementCheck.NO_BOOKING))
    }

    @Test
    fun acknowledgementIsKeptAcrossReImportWhileTheFindingIsStillThere() {
        val s = repo.acknowledgeFinding(import(empty(), older).state, "2030-10-10", StatementCheck.AUTO_DELIMITED)
        val again = import(s, older).state
        assertEquals(setOf("2030-10-10|AUTO_DELIMITED"), again.statementChecks.getValue("2030-10").acknowledged)
    }

    @Test
    fun aNewerStatementThatFixesADayDropsTheFindingAndItsAcknowledgement() {
        var s = import(empty(), older).state
        s = repo.acknowledgeFinding(s, "2030-10-09", StatementCheck.NO_BOOKING)
        s = repo.acknowledgeFinding(s, "2030-10-10", StatementCheck.AUTO_DELIMITED)
        val newer = statement(full("07", "MO"), full("08", "TU"), full("09", "WE"), full("10", "TH"))
        val result = import(s, newer)
        assertTrue(result.findings.isEmpty())
        val check = result.state.statementChecks.getValue("2030-10")
        assertTrue(check.findings.isEmpty())
        assertTrue(check.acknowledged.isEmpty())
    }

    @Test
    fun addingAnEntryOnAFlaggedDayAcknowledgesItsRedMissingBookingFindings() {
        val s = import(empty(), older).state
        val added = assertNotNull(repo.addWorkEntry(s, "2030-10-09", "08:00", "16:30", 30.0, null).state)
        val ack = added.statementChecks.getValue("2030-10").acknowledged
        assertEquals(setOf("2030-10-09|NO_BOOKING"), ack)
    }

    @Test
    fun editingTheEntryOfAFlaggedDayAcknowledgesTheIncompleteBooking() {
        val s = import(empty(), older).state
        // the statement had only the clock-in: the user adds the day by hand, then corrects the end time
        val withEntry = assertNotNull(repo.addWorkEntry(s, "2030-10-08", "08:00", "12:00", 0.0, null).state)
        val unacked = repo.unacknowledgeFinding(withEntry, "2030-10-08", StatementCheck.INCOMPLETE_BOOKING)
        assertEquals(1, repo.openFindings(unacked, 2030, 10).count { it.date == "2030-10-08" })
        val id = unacked.dailyRecords.getValue("2030-10-08").single().id
        val edited = assertNotNull(repo.updateEntry(unacked, id, "2030-10-08", "08:00", "16:30", 30.0, null).state)
        assertTrue("2030-10-08|INCOMPLETE_BOOKING" in edited.statementChecks.getValue("2030-10").acknowledged)
    }

    @Test
    fun editingDoesNotAcknowledgeYellowFindings() {
        val s = import(empty(), older).state
        val id = s.dailyRecords.getValue("2030-10-10").single().id
        val edited = assertNotNull(repo.updateEntry(s, id, "2030-10-10", "08:00", "16:00", 30.0, null).state)
        assertTrue(edited.statementChecks.getValue("2030-10").acknowledged.isEmpty())
    }

    @Test
    fun clearAllResetsTheChecks() {
        val s = import(empty(), older).state
        assertTrue(repo.clearAllHistory(s).statementChecks.isEmpty())
        assertTrue(repo.deleteAllEntries(s).statementChecks.isEmpty())
    }

    @Test
    fun checksSurviveSavingAndLoading() {
        val s = repo.acknowledgeFinding(import(empty(), older).state, "2030-10-09", StatementCheck.NO_BOOKING)
        repo.saveState(s)
        val loaded = repo.loadState()
        assertEquals(s.statementChecks, loaded.statementChecks)
        assertEquals(s.statementChecks, assertNotNull(repo.deserializeState(repo.serializeState(s))).statementChecks)
    }

    @Test
    fun anOldStateWithoutStatementChecksStillLoads() {
        val old = repo.serializeState(empty()).replace(Regex(""",?\s*"statementChecks"\s*:\s*\{\s*}"""), "")
        assertTrue("statementChecks" !in old)
        val loaded = assertNotNull(repo.deserializeState(old))
        assertTrue(loaded.statementChecks.isEmpty())
        store["tracker_state"] = old
        assertEquals("Oktober", repo.loadState().aktuellerMonat)
    }

    @Test
    fun aRejectedImportReportsTheFindingsButStoresNothing() {
        // an own entry that clashes with a booking rejects the month
        val own = assertNotNull(repo.addWorkEntry(empty(), "2030-10-07", "09:00", "12:00", 0.0, null).state)
        val result = import(own, older)
        assertTrue(result.rejected)
        assertEquals(3, result.findings.size)
        assertTrue(result.state.statementChecks.isEmpty())
    }
}
