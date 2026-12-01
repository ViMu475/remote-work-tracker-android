package com.remotework.tracker

import android.content.Context
import android.content.SharedPreferences
import kotlinx.datetime.LocalDate
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Work location, editing imported entries and the flextime monitor through the repository: statement import,
 * saving, deleting, free days, closing a month, older statements, backup (scenarios of the desktop tests
 * test_flex_monitor.py and test_entry_location.py). All values are invented round numbers; the date is frozen
 * at Sunday 15 March 2026.
 */
class FlexMonitorRepositoryTest {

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
    private val today = LocalDate(2026, 3, 15)
    private val tol = 1e-9

    private fun empty() = repo.recalculateMonthlyTotals(
        TrackerState(
            aktuellerMonat = "März", aktuellesJahr = 2026,
            currentMonthData = MonthData("März", 2026, 40.0, 0.0, 0.0, 0.0, 0.0),
            currentQuartal = "Q1/2026"
        )
    )

    private val flex = FlexBalance(37.0, 2.0, 39.0, 2026, 3, keyDate = "2026-03-10", credited = mapOf("2026-03-09" to 8.0, "2026-03-10" to 10.0))

    /** A booking of a statement, with the break the time system deducts. */
    private fun session(day: String, start: String, end: String, remote: Boolean = true) = ParsedWorkEntry(day, start, end, 0.0, null, remote)

    private fun withBreaks(sessions: List<ParsedWorkEntry>): List<ParsedWorkEntry> = sessions.groupBy { it.datum }.flatMap { (_, day) ->
        val pauses = TrackerCalculations.assignStatementBreaks(day.map { it.startTime to it.endTime })
        day.mapIndexed { i, s -> s.copy(pauseMinutes = pauses[i]) }
    }

    private fun import(s: TrackerState, sessions: List<ParsedWorkEntry>, balance: FlexBalance? = null, replace: Boolean = false) =
        repo.importStatement(s, withBreaks(sessions), balance, if (replace) MonthRef(2026, 3) else null)

    /** No entries; a statement up to Tuesday 10 March with a balance of 39 h. */
    private fun monitored(): TrackerState =
        import(empty(), listOf(session("2026-03-09", "08:00", "16:30"), session("2026-03-10", "08:00", "18:00", remote = false)), flex).state

    private fun monitor(s: TrackerState) = assertNotNull(FlexMonitor.compute(s, today))

    private fun entries(s: TrackerState, day: String) = s.dailyRecords[day] ?: emptyList()

    /** 10.25 h net on a day after the key date; the time system credits 10 h: +2 h. */
    private fun longDay(s: TrackerState, day: String = "2026-03-11") =
        repo.addWorkEntry(s, day, "08:00", "19:00", 45.0, null, WorkLocations.OFFICE).state!!

    private fun edit(s: TrackerState, e: WorkEntry, start: String = e.startTime, end: String = e.endTime, pause: Double = e.pauseMinutes,
                     location: String? = e.location, remote: Double? = null): OperationResult =
        repo.updateEntry(s, e.id, e.datum, start, end, pause, remote, location)

    // ---- the monitor through the app ----

    @Test
    fun theStatementIsTheStart() {
        val s = monitored()
        assertEquals("2026-03-10", s.gleitzeitSaldo!!.keyDate)
        assertEquals(mapOf("2026-03-09" to 8.0, "2026-03-10" to 10.0), s.gleitzeitSaldo!!.credited)
        val m = monitor(s)
        assertEquals(39.0, m.current, tol)
        assertEquals(FlexStatus.YELLOW_POS, m.status)
        assertEquals(listOf("2026-03-11", "2026-03-12", "2026-03-13"), m.unrecordedDays)
    }

    @Test
    fun anEntryAfterTheKeyDateMovesTheBalanceAndDeletingItMovesItBack() {
        val s = longDay(monitored())
        val m = monitor(s)
        assertEquals(41.0, m.current, tol)
        assertEquals(FlexStatus.RED_POS, m.status)
        assertEquals(1.0, m.overBy, tol)
        assertTrue(m.mustInform)
        assertFalse("2026-03-11" in m.unrecordedDays)
        val deleted = repo.deleteEntry(s, entries(s, "2026-03-11").single().id)
        assertEquals(39.0, monitor(deleted).current, tol)
    }

    @Test
    fun correctingAnImportedDayCountsTheDifference() {
        val s = monitored()
        val updated = edit(s, entries(s, "2026-03-10").single(), end = "15:00", pause = 30.0, location = WorkLocations.OFFICE).state!!
        val m = monitor(updated)
        assertEquals(-3.5, m.corrections, tol)                              // 6.5 h instead of the credited 10 h
        assertEquals(35.5, m.current, tol)
    }

    @Test
    fun markingFreeDays() {
        var s = FlexMonitor.setFreeDay(monitored(), "2026-03-11", FlexMonitor.FLEX_DAY).state!!
        assertEquals(31.0, monitor(s).current, tol)
        assertEquals(listOf("2026-03-12", "2026-03-13"), monitor(s).unrecordedDays)
        s = FlexMonitor.setFreeDay(s, "2026-03-12", FlexMonitor.LEAVE).state!!
        assertEquals(31.0, monitor(s).current, tol)
        assertEquals(listOf("2026-03-13"), monitor(s).unrecordedDays)
        s = FlexMonitor.setFreeDay(s, "2026-03-11", null).state!!
        assertEquals(39.0, monitor(s).current, tol)
        assertEquals(mapOf("2026-03-12" to FlexMonitor.LEAVE), s.flexFreeDays)
    }

    @Test
    fun aBackupKeepsKeyDateCreditedHoursAndFreeDays() {
        val s = FlexMonitor.setFreeDay(monitored(), "2026-03-12", FlexMonitor.LEAVE).state!!
        val backup = repo.serializeState(s)
        repo.clearAllHistory(s)
        val restored = repo.restoreState(backup).state!!
        assertEquals("2026-03-10", restored.gleitzeitSaldo!!.keyDate)
        assertEquals(s.gleitzeitSaldo!!.credited, restored.gleitzeitSaldo!!.credited)
        assertEquals(mapOf("2026-03-12" to FlexMonitor.LEAVE), restored.flexFreeDays)
        assertEquals(39.0, monitor(restored).current, tol)
    }

    @Test
    fun aBackupKeepsTheCarriedHours() {
        val closed = repo.closeSpecificMonth(longDay(monitored()), 2026, 3).first
        val restored = repo.restoreState(repo.serializeState(closed)).state!!
        assertEquals(2.0, restored.gleitzeitSaldo!!.carried!!, tol)
        assertEquals("2026-03-31", restored.gleitzeitSaldo!!.carriedUntil)
    }

    @Test
    fun aDayAtExactlyItsTargetChangesNothing() {
        val s = repo.addWorkEntry(monitored(), "2026-03-11", "08:00", "16:30", 30.0, null, WorkLocations.REMOTE).state!!
        val m = monitor(s)
        assertEquals(39.0, m.current, tol)
        assertEquals(listOf(FlexChange("2026-03-11", 8.0, 0.0, 8.0, null, FlexChangeKind.AFTER)), m.changes)
    }

    @Test
    fun aDayTheStatementDidNotCreditCountsFully() {
        val newer = import(monitored(), emptyList(), flex.copy(keyDate = "2026-03-12")).state
        val m = monitor(repo.addWorkEntry(newer, "2026-03-11", "08:00", "16:30", 30.0, null, WorkLocations.REMOTE).state!!)
        assertEquals(47.0, m.current, tol)
        assertEquals(8.0, m.corrections, tol)
    }

    // ---- deleting, closing a month, older statements ----

    @Test
    fun deletingAllEntriesResetsTheFlextime() {
        val s = FlexMonitor.setFreeDay(longDay(monitored()), "2026-03-12", FlexMonitor.FLEX_DAY).state!!
        val reset = repo.deleteAllEntries(s)
        assertNull(FlexMonitor.compute(reset, today))
        assertNull(reset.gleitzeitSaldo)
        assertTrue(reset.flexFreeDays.isEmpty())
        assertTrue(reset.dailyRecords.isEmpty())
        assertEquals(listOf(Triple(2026, 3, 39.0)), reset.gleitzeitVerlauf.map { Triple(it.jahr, it.monat, it.gesamt) })   // the trend keeps it
        // after the reset a statement starts it again
        val again = import(reset, listOf(session("2026-03-09", "08:00", "16:30")), flex).state
        assertEquals(39.0, monitor(again).current, tol)
    }

    @Test
    fun clearingTheWholeHistoryAlsoForgetsFreeDays() {
        val s = FlexMonitor.setFreeDay(longDay(monitored()), "2026-03-12", FlexMonitor.FLEX_DAY).state!!
        val cleared = repo.clearAllHistory(s)
        assertNull(cleared.gleitzeitSaldo)
        assertTrue(cleared.flexFreeDays.isEmpty())
        assertNull(FlexMonitor.compute(cleared, today))
    }

    @Test
    fun closingTheMonthKeepsTheBalance() {
        var s = longDay(monitored())                                                   // +2
        s = edit(s, entries(s, "2026-03-10").single(), end = "15:00", pause = 30.0, location = WorkLocations.OFFICE).state!!   // -3.5
        s = FlexMonitor.setFreeDay(s, "2026-03-12", FlexMonitor.FLEX_DAY).state!!       // -8
        assertEquals(29.5, monitor(s).current, tol)
        val closed = repo.closeSpecificMonth(s, 2026, 3).first
        assertTrue(closed.dailyRecords.keys.none { it.startsWith("2026-03") })           // the entries are gone
        val m = monitor(closed)
        assertEquals(29.5, m.current, tol)
        assertEquals(-9.5, m.carried, tol)
        assertEquals("2026-03-31", m.carriedUntil)
        assertEquals(39.0, closed.gleitzeitSaldo!!.total!!, tol)                        // the statement itself is unchanged
        assertTrue(closed.flexFreeDays.isEmpty())
    }

    @Test
    fun aNewStatementReplacesTheCarriedHours() {
        val closed = repo.closeSpecificMonth(longDay(monitored()), 2026, 3).first
        val newer = flex.copy(total = 45.0, keyDate = "2026-03-13", carried = 99.0, carriedUntil = "2026-12-31")
        val s = import(closed, emptyList(), newer).state
        assertNull(s.gleitzeitSaldo!!.carried)
        assertNull(s.gleitzeitSaldo!!.carriedUntil)
        assertEquals(45.0, monitor(s).current, tol)
    }

    @Test
    fun anOlderStatementDoesNotReplaceANewerBalance() {
        val older = FlexBalance(10.0, 10.0, 20.0, 2026, 2, keyDate = "2026-02-27")
        val s = import(monitored(), emptyList(), older).state
        assertEquals(39.0, s.gleitzeitSaldo!!.total!!, tol)
        assertEquals(39.0, monitor(s).current, tol)
        assertEquals(listOf(2026 to 2, 2026 to 3), s.gleitzeitVerlauf.map { it.jahr to it.monat })
    }

    @Test
    fun anEarlierKeyDateOfTheSameMonthDoesNotReplaceEither() {
        val s = import(monitored(), emptyList(), flex.copy(total = 30.0, keyDate = "2026-03-06")).state
        assertEquals(39.0, s.gleitzeitSaldo!!.total!!, tol)
    }

    @Test
    fun cleaningKeepsKeyDateAndCreditedHoursAndDropsDamagedOnes() {
        val clean = repo.cleanFlexBalance(FlexBalance(total = 32.5, year = 2031, month = 3, keyDate = "2031-03-04",
            credited = mapOf("2031-03-03" to 8.5, "kaputt" to 1.0, "2031-03-05" to Double.NaN, "2031-03-06" to 99.0)))!!
        assertEquals("2031-03-04", clean.keyDate)
        assertEquals(mapOf("2031-03-03" to 8.5), clean.credited)
        for (key in listOf("2031-02-30", "04.03.2031", "kaputt")) assertNull(repo.cleanFlexBalance(FlexBalance(total = 1.0, keyDate = key))!!.keyDate)
    }

    // ---- importing a statement again keeps corrected days ----

    /** 11 March was imported and then corrected by hand (e.g. a missing clock-out filled in). */
    private fun corrected(): TrackerState {
        val s = import(empty(), listOf(session("2026-03-11", "08:00", "18:00", remote = false)), flex).state
        return edit(s, entries(s, "2026-03-11").single(), end = "15:00", pause = 30.0, location = WorkLocations.OFFICE).state!!
    }

    @Test
    fun aCorrectedDayStaysWhenTheStatementHasNoBookingForIt() {
        val s = import(corrected(), listOf(session("2026-03-12", "08:00", "16:30")), replace = true).state
        assertEquals(listOf(Triple("08:00", "15:00", true)), entries(s, "2026-03-11").map { Triple(it.startTime, it.endTime, it.edited) })
    }

    @Test
    fun aCorrectedDayIsReplacedWhenTheStatementHasTheCorrectedBooking() {
        val s = import(corrected(), listOf(session("2026-03-11", "08:00", "15:30", remote = false)), replace = true).state
        val day = entries(s, "2026-03-11").single()
        assertEquals(listOf("08:00", "15:30", WorkLocations.OFFICE), listOf(day.startTime, day.endTime, day.location))
        assertFalse(day.edited)
    }

    @Test
    fun unchangedImportsAreReplacedAsBefore() {
        val first = import(corrected(), listOf(session("2026-03-09", "07:00", "15:30")), replace = true).state
        val s = import(first, listOf(session("2026-03-09", "08:00", "16:30")), replace = true).state
        assertEquals(listOf("08:00" to WorkLocations.REMOTE), entries(s, "2026-03-09").map { it.startTime to it.location })
    }

    @Test
    fun aNewerKeyDateReplacesTheBalanceAndDropsCarriedHoursAnEarlierOneDoesNot() {
        val earlier = import(corrected(), listOf(session("2026-03-09", "08:00", "16:30")), flex.copy(total = 20.0, keyDate = "2026-03-06"), replace = true).state
        assertEquals(39.0, earlier.gleitzeitSaldo!!.total!!, tol)
        val newer = import(corrected(), listOf(session("2026-03-09", "08:00", "16:30")),
            flex.copy(total = 45.0, keyDate = "2026-03-13", carried = 5.0, carriedUntil = "2026-03-31"), replace = true).state
        assertEquals(45.0, newer.gleitzeitSaldo!!.total!!, tol)
        assertNull(newer.gleitzeitSaldo!!.carried)
    }

    // ---- A: choosing the work location ----

    private fun log(s: TrackerState = empty(), day: String = "2026-03-09", location: String? = null, remote: Double? = null,
                    start: String = "08:00", end: String = "16:30", pause: Double = 30.0) =
        repo.addWorkEntry(s, day, start, end, pause, remote, location)

    @Test
    fun anOfficeDayCountsAsWorkButNotAsRemote() {
        val s = log(location = WorkLocations.OFFICE).state!!
        val e = entries(s, "2026-03-09").single()
        assertEquals(Triple(WorkLocations.OFFICE, 0.0, 8.0), Triple(e.location, e.remoteStundenHeute, e.totalStundenHeute))
        assertEquals(0.0, s.currentMonthData.istRemoteStundenLaufend, tol)
        assertEquals(8.0, s.currentMonthData.istArbeitszeitLaufend, tol)
    }

    @Test
    fun aRemoteDayCountsFullyAsRemoteAndIgnoresStrayHours() {
        for (remote in listOf(null, 2.0, -1.0)) {
            val e = entries(log(location = WorkLocations.REMOTE, remote = remote).state!!, "2026-03-09").single()
            assertEquals(WorkLocations.REMOTE to 8.0, e.location to e.remoteStundenHeute)
        }
    }

    @Test
    fun anOfficeDayIgnoresStrayHours() {
        assertEquals(0.0, entries(log(location = WorkLocations.OFFICE, remote = 2.0).state!!, "2026-03-09").single().remoteStundenHeute, tol)
    }

    @Test
    fun aMixedDayTakesTheRemoteHours() {
        val e = entries(log(location = WorkLocations.MIXED, remote = 3.0).state!!, "2026-03-09").single()
        assertEquals(Triple(WorkLocations.MIXED, 3.0, 8.0), Triple(e.location, e.remoteStundenHeute, e.totalStundenHeute))
    }

    @Test
    fun aMixedDayWithoutValidHoursIsRejected() {
        val missing = log(location = WorkLocations.MIXED, remote = null)
        assertNull(missing.state)
        assertTrue(missing.error!!.lowercase().contains("gemischt"))
        assertNull(log(location = WorkLocations.MIXED, remote = 9.0).state)
        assertNull(log(location = WorkLocations.MIXED, remote = -1.0).state)
    }

    @Test
    fun aMixedDayWithAllOrNoHoursGetsTheMatchingLocation() {
        assertEquals(WorkLocations.REMOTE, entries(log(location = WorkLocations.MIXED, remote = 8.0).state!!, "2026-03-09").single().location)
        assertEquals(WorkLocations.OFFICE, entries(log(location = WorkLocations.MIXED, remote = 0.0).state!!, "2026-03-09").single().location)
    }

    @Test
    fun anUnknownLocationIsRejected() {
        for (bad in listOf("home", "REMOTE", "")) assertNull(log(location = bad).state, bad)
    }

    @Test
    fun withoutALocationTheHoursDecide() {
        assertEquals(WorkLocations.REMOTE to 8.0, entries(log(remote = null).state!!, "2026-03-09").single().let { it.location to it.remoteStundenHeute })
        assertEquals(WorkLocations.OFFICE, entries(log(remote = 0.0).state!!, "2026-03-09").single().location)
        assertEquals(WorkLocations.MIXED, entries(log(remote = 4.0).state!!, "2026-03-09").single().location)
    }

    @Test
    fun theLocationFollowsFromTheHoursForOlderEntries() {
        val cases = listOf(Triple(8.0, 8.0, WorkLocations.REMOTE), Triple(0.0, 8.0, WorkLocations.OFFICE), Triple(3.0, 8.0, WorkLocations.MIXED),
            Triple(0.0, 0.0, WorkLocations.REMOTE), Triple(7.999, 8.0, WorkLocations.REMOTE))
        for ((remote, total, want) in cases) {
            assertEquals(want, WorkLocations.fromHours(remote, total))
            assertEquals(want, WorkLocations.of(WorkEntry("x", "2026-03-09", "08:00", "16:30", 30.0, remote, total)))
        }
    }

    @Test
    fun theLocationCanBeChanged() {
        val s = log(location = WorkLocations.OFFICE).state!!
        val toRemote = edit(s, entries(s, "2026-03-09").single(), location = WorkLocations.REMOTE).state!!
        assertEquals(WorkLocations.REMOTE to 8.0, entries(toRemote, "2026-03-09").single().let { it.location to it.remoteStundenHeute })
        val toMixed = edit(toRemote, entries(toRemote, "2026-03-09").single(), location = WorkLocations.MIXED, remote = 2.0).state!!
        assertEquals(WorkLocations.MIXED to 2.0, entries(toMixed, "2026-03-09").single().let { it.location to it.remoteStundenHeute })
        val invalid = edit(toMixed, entries(toMixed, "2026-03-09").single(), location = "moon")
        assertNull(invalid.state)
    }

    @Test
    fun statementSessionsCarryTheirLocation() {
        val s = import(empty(), listOf(session("2026-03-09", "08:00", "16:30", remote = true), session("2026-03-10", "08:00", "16:30", remote = false))).state
        assertEquals(WorkLocations.REMOTE, entries(s, "2026-03-09").single().location)
        assertEquals(WorkLocations.OFFICE to 0.0, entries(s, "2026-03-10").single().let { it.location to it.remoteStundenHeute })
    }

    @Test
    fun theLastChoiceIsRemembered() {
        assertEquals(WorkLocations.REMOTE, repo.loadLastLocation())
        repo.saveLastLocation(WorkLocations.MIXED)
        assertEquals(WorkLocations.MIXED, repo.loadLastLocation())
        repo.saveLastLocation("moon")
        assertEquals(WorkLocations.MIXED, repo.loadLastLocation())
    }

    // ---- D: editing an imported entry ----

    @Test
    fun anEditedImportStaysAnImport() {
        val s = import(empty(), listOf(session("2026-03-11", "08:00", "17:00", remote = false))).state
        val e = entries(s, "2026-03-11").single()
        val u = entries(edit(s, e, end = "16:00").state!!, "2026-03-11").single()
        assertEquals(SOURCE_PDF_IMPORT, u.source)
        assertTrue(u.edited)
        assertEquals(Triple("16:00", WorkLocations.OFFICE, e.id), Triple(u.endTime, u.location, u.id))
    }

    @Test
    fun anEditedManualEntryStaysManual() {
        val s = log(location = WorkLocations.OFFICE).state!!
        val u = entries(edit(s, entries(s, "2026-03-09").single(), end = "16:00").state!!, "2026-03-09").single()
        assertNull(u.source)
        assertFalse(u.edited)
    }

    @Test
    fun aNewerStatementCorrectsAnEditedImport() {
        val s = import(empty(), listOf(session("2026-03-11", "08:00", "18:00", remote = false))).state
        val edited = edit(s, entries(s, "2026-03-11").single(), end = "15:00").state!!
        val result = import(edited, listOf(session("2026-03-11", "08:30", "15:00", remote = false)))
        assertTrue(result.errors.isEmpty())
        assertEquals(0 to 1, result.added to result.corrected)
        val day = entries(result.state, "2026-03-11").single()
        assertEquals(Triple("08:30", "15:00", SOURCE_PDF_IMPORT), Triple(day.startTime, day.endTime, day.source))
        assertFalse(day.edited)
    }

    @Test
    fun aNewerStatementReplacesAnUneditedImportWithOtherTimes() {
        // the time system corrected the booking (other end, other place): the newer statement wins
        val s = import(empty(), listOf(session("2026-03-11", "08:00", "15:00", remote = true))).state
        val result = import(s, listOf(session("2026-03-11", "08:00", "16:00", remote = false)))
        assertTrue(result.errors.isEmpty(), result.errors.toString())
        assertEquals(Triple(1, 1, 0), Triple(result.imported, result.corrected, result.added))
        val day = entries(result.state, "2026-03-11").single()
        assertEquals(Triple("08:00", "16:00", WorkLocations.OFFICE), Triple(day.startTime, day.endTime, day.location))
        assertEquals(0.0, day.remoteStundenHeute, tol)
    }

    @Test
    fun anOwnEntryWithTheStatementTimesIsConfirmed() {
        val s = log(day = "2026-03-11", start = "08:00", end = "16:00", pause = 30.0, location = WorkLocations.REMOTE).state!!
        val result = import(s, listOf(session("2026-03-11", "08:00", "16:00", remote = true)))
        assertTrue(result.errors.isEmpty(), result.errors.toString())
        assertEquals(Triple(1, 1, 0), Triple(result.imported, result.confirmed, result.added))
        assertEquals(SOURCE_PDF_IMPORT, entries(result.state, "2026-03-11").single().source)
    }

    @Test
    fun aStatementNeverReplacesAManualEntry() {
        val s = log(day = "2026-03-11", start = "08:00", end = "12:00", pause = 0.0, location = WorkLocations.OFFICE).state!!
        val result = import(s, listOf(session("2026-03-11", "09:00", "15:00", remote = false)))
        assertEquals(0, result.imported)
        assertEquals(1, result.errors.size)
        assertTrue("Eigener Eintrag 08:00-12:00 weicht vom Nachweis 09:00-15:00 ab" in result.errors.single(), result.errors.single())
        val day = entries(result.state, "2026-03-11").single()
        assertNull(day.source)
        assertEquals("12:00", day.endTime)
    }

    @Test
    fun aDayWithTwoSessionsCanBeImportedTwice() {
        val sessions = listOf(session("2026-03-12", "08:00", "11:00", remote = true), session("2026-03-12", "11:30", "16:30", remote = false))
        val result = import(import(empty(), sessions).state, sessions)
        assertTrue(result.errors.isEmpty())
        assertEquals(Triple(2, 2, 0), Triple(result.imported, result.corrected, result.added))
        assertEquals(listOf("08:00" to WorkLocations.REMOTE, "11:30" to WorkLocations.OFFICE),
            entries(result.state, "2026-03-12").map { it.startTime to it.location }.sortedBy { it.first })
    }

    @Test
    fun aNewStatementWithASplitDayReplacesOneEditedImport() {
        val s = import(empty(), listOf(session("2026-03-13", "08:00", "16:00"))).state
        val edited = edit(s, entries(s, "2026-03-13").single(), start = "08:30").state!!
        val result = import(edited, listOf(session("2026-03-13", "08:00", "11:00"), session("2026-03-13", "11:30", "16:00", remote = false)))
        assertTrue(result.errors.isEmpty())
        assertEquals(1 to 1, result.added to result.corrected)
        assertEquals(listOf("08:00", "11:30"), entries(result.state, "2026-03-13").map { it.startTime }.sorted())
    }
}
