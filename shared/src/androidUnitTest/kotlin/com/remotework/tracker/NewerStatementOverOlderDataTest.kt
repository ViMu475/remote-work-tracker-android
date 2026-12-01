package com.remotework.tracker

import android.content.Context
import android.content.SharedPreferences
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Regression: a newer statement of the same month must leave the app exactly at the statement's bookings
 * (port of the desktop tests TestNewerStatementOverOlderData and the batch case for typed entries).
 *
 * Scenario (invented round values): an earlier statement booked a day remote with an early end; the user typed
 * two later days by hand. The newer statement corrects the first day (later end, office) and books the two typed
 * days with exactly the typed times. Before the fix this gave three overlap errors and kept the old version of
 * the corrected day (remote quota too high).
 */
class NewerStatementOverOlderDataTest {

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
    private val tol = 1e-9
    private val days = listOf("2026-03-09", "2026-03-10", "2026-03-11", "2026-03-12")

    private fun empty() = repo.recalculateMonthlyTotals(
        TrackerState(
            aktuellerMonat = "März", aktuellesJahr = 2026,
            currentMonthData = MonthData("März", 2026, 40.0, 0.0, 0.0, 0.0, 0.0),
            currentQuartal = "Q1/2026"
        )
    )

    private fun session(day: String, start: String, end: String, remote: Boolean = true) = ParsedWorkEntry(day, start, end, 0.0, null, remote)

    /** The break the time system deducts, per day (as the statement parser does). */
    private fun withBreaks(sessions: List<ParsedWorkEntry>): List<ParsedWorkEntry> = sessions.groupBy { it.datum }.flatMap { (_, day) ->
        val pauses = TrackerCalculations.assignStatementBreaks(day.map { it.startTime to it.endTime })
        day.mapIndexed { i, s -> s.copy(pauseMinutes = pauses[i]) }
    }

    private fun import(s: TrackerState, sessions: List<ParsedWorkEntry>, replace: Boolean = false, balance: FlexBalance? = null) =
        repo.importStatement(s, withBreaks(sessions), balance, if (replace) MonthRef(2026, 3) else null)

    private fun json(s: TrackerState) = Json.encodeToString(TrackerState.serializer(), s)

    private fun log(s: TrackerState, day: String, start: String, end: String, pause: Double = 30.0) =
        repo.addWorkEntry(s, day, start, end, pause, null, WorkLocations.REMOTE).state!!

    private fun entries(s: TrackerState, day: String) = s.dailyRecords[day] ?: emptyList()

    private val old = listOf(
        session("2026-03-09", "08:00", "15:00", remote = true),
        session("2026-03-10", "08:00", "16:30", remote = false)
    )
    private val new = listOf(
        session("2026-03-09", "08:00", "16:00", remote = false),   // corrected: end and place
        session("2026-03-10", "08:00", "16:30", remote = false),   // unchanged
        session("2026-03-11", "08:00", "17:00", remote = true),    // typed by hand before, same times
        session("2026-03-12", "09:00", "17:00", remote = true)     // typed by hand before, same times
    )

    /** The older statement imported, the two later days typed by hand. */
    private fun setup(): TrackerState {
        var s = import(empty(), old).state
        s = log(s, "2026-03-11", "08:00", "17:00")
        return log(s, "2026-03-12", "09:00", "17:00")
    }

    private fun bookings(s: TrackerState) =
        days.flatMap { d -> entries(s, d).map { listOf(d, it.startTime, it.endTime, it.location) } }.sortedBy { it.joinToString() }

    private fun expected() =
        new.map { listOf(it.datum, it.startTime, it.endTime, if (it.isRemote) WorkLocations.REMOTE else WorkLocations.OFFICE) }
            .sortedBy { it.joinToString() }

    // ---- single import ----

    @Test
    fun noErrorsAndTheAppMatchesTheStatement() {
        val result = import(setup(), new)
        assertTrue(result.errors.isEmpty(), result.errors.toString())
        assertEquals(listOf(0, 2, 2), listOf(result.added, result.corrected, result.confirmed))
        assertEquals(4, result.imported)
        assertEquals(expected(), bookings(result.state))
        assertTrue(days.flatMap { entries(result.state, it) }.all { it.source == SOURCE_PDF_IMPORT })
    }

    @Test
    fun remoteHoursFollowTheCorrectedDay() {
        val s = import(setup(), new).state
        assertEquals(0.0, entries(s, "2026-03-09").single().remoteStundenHeute, tol)
        val remote = days.flatMap { entries(s, it) }.sumOf { it.remoteStundenHeute }
        assertEquals(8.5 + 7.5, remote, tol)                      // only the two remote days (11th, 12th), 30 min break each
        assertEquals(8.5 + 7.5, s.currentMonthData.istRemoteStundenLaufend, tol)
    }

    @Test
    fun loadingTheNewerStatementAgainChangesNothing() {
        val first = import(setup(), new).state
        val again = import(first, new)
        assertTrue(again.errors.isEmpty(), again.errors.toString())
        assertEquals(0, again.added)
        assertEquals(4, again.corrected)
        assertEquals(bookings(first), bookings(again.state))
    }

    @Test
    fun anOlderStatementAfterTheNewerOneDoesNotBringBackOldTimes() {
        // a statement is the authority for its own bookings; reloading the older one replaces again, but the
        // newer one loaded afterwards restores the correct state: the order of loading never leaves both
        val s = import(import(import(setup(), new).state, old).state, new).state
        assertEquals(expected(), bookings(s))
        assertTrue(days.all { entries(s, it).size == 1 })
    }

    @Test
    fun anOwnEntryWithOtherTimesIsKeptAndNamedInTheError() {
        val s = log(import(empty(), old).state, "2026-03-11", "08:00", "12:00", pause = 0.0)
        val result = import(s, new)
        assertEquals(1, result.errors.size, result.errors.toString())      // the other days import cleanly
        val error = result.errors.single()
        assertTrue(error.startsWith("2026-03-11: "), error)
        assertEquals("2026-03-11: Eigener Eintrag 08:00-12:00 weicht vom Nachweis 08:00-17:00 ab – bitte prüfen", error)
        val day = entries(result.state, "2026-03-11").single()
        assertEquals("12:00", day.endTime)
        assertNull(day.source)
    }

    @Test
    fun aSplitDayCorrectedPartReplacesOnlyItsOwnImport() {
        val s = import(empty(), listOf(session("2026-03-13", "08:00", "11:00"), session("2026-03-13", "12:00", "16:00", remote = false))).state
        val result = import(s, listOf(session("2026-03-13", "08:00", "11:30"), session("2026-03-13", "12:00", "16:00", remote = false)))
        assertTrue(result.errors.isEmpty(), result.errors.toString())
        assertEquals(listOf("08:00" to "11:30", "12:00" to "16:00"),
            entries(result.state, "2026-03-13").map { it.startTime to it.endTime }.sortedBy { it.first })
    }

    @Test
    fun twoSessionsOfOneRequestNeverReplaceEachOther() {
        val result = import(empty(), listOf(session("2026-03-13", "08:00", "12:00"), session("2026-03-13", "11:00", "15:00")))
        assertEquals(1, result.imported)
        assertEquals(1, result.errors.size)
        assertEquals(listOf("08:00" to "12:00"), entries(result.state, "2026-03-13").map { it.startTime to it.endTime })
    }

    @Test
    fun theFlextimeMonitorCountsTheCorrectedDayOnce() {
        val s = import(setup(), new).state
        assertEquals(listOf(7.5), entries(s, "2026-03-09").map { it.totalStundenHeute })   // 08:00-16:00 minus 30 min, once
    }

    @Test
    fun aBookingOverlappingTwoEarlierImportsLeavesBothInPlace() {
        // only one earlier import is replaced (the earliest); the other is still in the way, so nothing changes
        val s = import(empty(), listOf(session("2026-03-13", "08:00", "10:00"), session("2026-03-13", "10:30", "12:00"))).state
        val result = import(s, listOf(session("2026-03-13", "09:00", "11:00")))
        assertEquals(1, result.errors.size, result.errors.toString())
        assertEquals(listOf("08:00" to "10:00", "10:30" to "12:00"),
            entries(result.state, "2026-03-13").map { it.startTime to it.endTime }.sortedBy { it.first })
    }

    // ---- importing a month again (earlier statement entries of the month replaced) ----

    @Test
    fun replacingTheMonthAlsoMatchesTheStatement() {
        val result = import(setup(), new, replace = true)
        assertTrue(result.errors.isEmpty(), result.errors.toString())
        assertEquals(2, result.confirmed)
        assertEquals(expected(), bookings(result.state))
    }

    // ---- month check: own entries with other times reject the whole month ----

    private val oldBalance = FlexBalance(10.0, 2.0, 12.0, 2026, 2)
    private val newBalance = FlexBalance(12.0, 3.0, 15.0, 2026, 3)

    /** February balance and a March statement imported; 16 March typed by hand from 08:00 to 12:00. */
    private fun withClash(): TrackerState {
        val s = import(empty(), listOf(session("2026-03-09", "08:00", "15:00")), balance = oldBalance).state
        return log(s, "2026-03-16", "08:00", "12:00", pause = 0.0)
    }

    private val corrected = listOf(session("2026-03-09", "08:00", "16:00", remote = false), session("2026-03-16", "09:00", "15:00"))

    @Test
    fun aMonthWithAClashingOwnEntryIsRejectedAndNothingChanges() {
        val before = withClash()
        val snapshot = json(before)
        val result = import(before, corrected, replace = true, balance = newBalance)
        assertTrue(result.rejected)
        assertEquals(listOf("2026-03-16: Eigener Eintrag 08:00-12:00 weicht vom Nachweis 09:00-15:00 ab – Monat nicht übernommen, bitte prüfen"),
            result.errors)
        assertEquals(Triple(0, 0, 0), Triple(result.imported, result.corrected, result.confirmed))
        assertEquals(snapshot, json(result.state))                          // byte-identical
        assertEquals(snapshot, json(before))                                // the caller's state is untouched too
        assertEquals(before.gleitzeitSaldo, result.state.gleitzeitSaldo)    // no new flextime balance
        assertEquals(before.gleitzeitVerlauf, result.state.gleitzeitVerlauf) // no new statement month in the trend
        assertEquals("15:00", entries(result.state, "2026-03-09").single().endTime)   // the old import is not replaced
    }

    @Test
    fun twoClashingDaysGiveTwoErrors() {
        val s = log(log(empty(), "2026-03-16", "08:00", "12:00", pause = 0.0), "2026-03-17", "13:00", "18:00", pause = 0.0)
        val result = import(s, listOf(session("2026-03-16", "09:00", "15:00"), session("2026-03-17", "08:00", "16:00")), replace = true)
        assertTrue(result.rejected)
        assertEquals(listOf("2026-03-16", "2026-03-17"), result.errors.map { it.substringBefore(":") })
        assertEquals(json(s), json(result.state))
    }

    @Test
    fun severalOwnEntriesOfOneDayAreNamedInOneError() {
        val s = log(log(empty(), "2026-03-16", "08:00", "10:00", pause = 0.0), "2026-03-16", "11:00", "13:00", pause = 0.0)
        val result = import(s, listOf(session("2026-03-16", "09:00", "15:00")), replace = true)
        assertEquals(listOf("2026-03-16: Eigener Eintrag 08:00-10:00, 11:00-13:00 weicht vom Nachweis 09:00-15:00 ab – Monat nicht übernommen, bitte prüfen"),
            result.errors)
    }

    @Test
    fun onlyIdenticalOwnEntriesAreImportedAndConfirmed() {
        val s = log(log(empty(), "2026-03-16", "08:00", "16:30"), "2026-03-17", "09:00", "17:00")
        val result = import(s, listOf(session("2026-03-16", "08:00", "16:30"), session("2026-03-17", "09:00", "17:00")), replace = true, balance = newBalance)
        assertFalse(result.rejected)
        assertTrue(result.errors.isEmpty(), result.errors.toString())
        assertEquals(Triple(2, 2, 0), Triple(result.imported, result.confirmed, result.added))
        assertTrue(listOf("2026-03-16", "2026-03-17").all { entries(result.state, it).single().source == SOURCE_PDF_IMPORT })
        assertEquals(15.0, result.state.gleitzeitSaldo!!.total!!, tol)
    }

    @Test
    fun typedEntriesWithTheStatementTimesAreConfirmedNotAClash() {
        val s = log(empty(), "2026-03-16", "08:00", "16:30")
        val result = import(s, listOf(session("2026-03-16", "08:00", "16:30")), replace = true)
        assertFalse(result.rejected)
        assertTrue(result.errors.isEmpty(), result.errors.toString())
        val only = entries(result.state, "2026-03-16").single()
        assertEquals(Triple(SOURCE_PDF_IMPORT, "08:00", "16:30"), Triple(only.source, only.startTime, only.endTime))
    }

    @Test
    fun anOwnEntryOnADayWithoutABookingIsNoClashAndIsKept() {
        val s = log(empty(), "2026-03-18", "08:00", "12:00", pause = 0.0)
        val result = import(s, listOf(session("2026-03-16", "08:00", "16:30")), replace = true)
        assertFalse(result.rejected)
        assertTrue(result.errors.isEmpty(), result.errors.toString())
        val kept = entries(result.state, "2026-03-18").single()
        assertNull(kept.source)
        assertEquals("08:00" to "12:00", kept.startTime to kept.endTime)
    }

    @Test
    fun aTouchingOwnEntryIsNoClash() {
        val s = log(empty(), "2026-03-16", "15:00", "17:00", pause = 0.0)
        val result = import(s, listOf(session("2026-03-16", "08:00", "15:00")), replace = true)
        assertFalse(result.rejected)
        assertTrue(result.errors.isEmpty(), result.errors.toString())
        assertEquals(listOf("08:00" to SOURCE_PDF_IMPORT, "15:00" to null),
            entries(result.state, "2026-03-16").map { it.startTime to it.source }.sortedBy { it.first })
    }

    @Test
    fun afterTheClashingEntryIsFixedTheSameImportSucceeds() {
        val s = withClash()
        assertTrue(import(s, corrected, replace = true).rejected)
        val own = entries(s, "2026-03-16").single()
        val fixed = repo.updateEntry(s, own.id, own.datum, "09:00", "15:00", 30.0, null, WorkLocations.REMOTE).state!!
        val result = import(fixed, corrected, replace = true, balance = newBalance)
        assertFalse(result.rejected)
        assertTrue(result.errors.isEmpty(), result.errors.toString())
        assertEquals(1, result.confirmed)
        assertEquals("16:00", entries(result.state, "2026-03-09").single().endTime)
        assertEquals(15.0, result.state.gleitzeitSaldo!!.total!!, tol)
    }

    @Test
    fun afterTheClashingEntryIsDeletedTheSameImportSucceeds() {
        val s = withClash()
        val deleted = repo.deleteEntry(s, entries(s, "2026-03-16").single().id)
        val result = import(deleted, corrected, replace = true)
        assertFalse(result.rejected)
        assertTrue(result.errors.isEmpty(), result.errors.toString())
        assertEquals(listOf("09:00" to SOURCE_PDF_IMPORT), entries(result.state, "2026-03-16").map { it.startTime to it.source })
    }

    @Test
    fun withoutTheMonthCheckAClashingOwnEntryOnlyFailsItsBooking() {
        val result = import(withClash(), corrected)
        assertFalse(result.rejected)
        assertEquals(listOf("2026-03-16: Eigener Eintrag 08:00-12:00 weicht vom Nachweis 09:00-15:00 ab – bitte prüfen"), result.errors)
        assertEquals("16:00", entries(result.state, "2026-03-09").single().endTime)
    }

    @Test
    fun theSingleEntryImportAlsoReplacesAnUneditedImportWithOtherTimes() {
        val s = repo.importWorkEntry(empty(), "2026-03-11", "08:00", "15:00", 30.0, null).state!!
        val fixed = repo.importWorkEntry(s, "2026-03-11", "08:00", "16:00", 30.0, 0.0)
        assertTrue(fixed.isSuccess, fixed.error)
        val day = entries(fixed.state!!, "2026-03-11").single()
        assertEquals(Triple("16:00", WorkLocations.OFFICE, 0.0), Triple(day.endTime, day.location, day.remoteStundenHeute))
    }
}
