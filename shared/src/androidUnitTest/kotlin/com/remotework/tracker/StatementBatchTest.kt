package com.remotework.tracker

import android.content.Context
import android.content.SharedPreferences
import kotlinx.datetime.DayOfWeek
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
 * Rules of the batch import (release 1.3.5, port of the desktop `statement_import.py`), with invented statements:
 * limits, errors per file, order by statement period, a newer statement replacing an older import, conflicts with own
 * entries, the flextime balance of the newest statement, the statement check per month.
 */
class StatementBatchTest {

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
    private val today = LocalDate(2031, 12, 6)
    private val wd = mapOf(DayOfWeek.MONDAY to "MO", DayOfWeek.TUESDAY to "DI", DayOfWeek.WEDNESDAY to "MI",
        DayOfWeek.THURSDAY to "DO", DayOfWeek.FRIDAY to "FR", DayOfWeek.SATURDAY to "SA", DayOfWeek.SUNDAY to "SO")

    private fun empty() = repo.recalculateMonthlyTotals(TrackerState(
        aktuellerMonat = "Dezember", aktuellesJahr = 2031,
        currentMonthData = MonthData("Dezember", 2031, 40.0, 0.0, 0.0, 0.0, 0.0), currentQuartal = "Q4/2031"))

    private fun two(v: Int) = v.toString().padStart(2, '0')
    private fun num(v: Double) = IndustrialTime.centiText(Math.round(kotlin.math.abs(v) * 100), true) + if (v < 0) "-" else ""

    /**
     * A German statement of [year]/[month]: every workday up to [lastDay] 08:00-16:30 (Mondays remote), [special]
     * replaces the bookings of a day ("" = no booking, a text with ":" only = a raw line), flextime [total].
     */
    private fun statement(
        year: Int, month: Int, lastDay: Int = 10, total: Double? = 10.0, keyDay: Int = lastDay,
        special: Map<Int, List<Pair<String, String>>> = emptyMap(), header: Boolean = true, rawLines: Map<Int, String> = emptyMap(),
        endMonth: Int = month, messages: List<String> = emptyList()
    ): String {
        val first = LocalDate(year, month, 1)
        val lines = ArrayList<String>()
        lines.add("Zeitnachweis (erfundene Daten)")
        if (header) lines.add("vom 01.${two(month)}.$year bis 28.${two(endMonth)}.$year")
        lines.add("Stichtag ${two(keyDay)}.${two(month)}.$year")
        var day = first
        while (day.monthNumber == month && day.dayOfMonth <= lastDay) {
            val label = "${two(day.dayOfMonth)} ${wd[day.dayOfWeek]}"
            val remote = day.dayOfWeek == DayOfWeek.MONDAY
            val kind = if (remote) "Remote Work" else "Anwesend"
            val raw = rawLines[day.dayOfMonth]
            val bookings = special[day.dayOfMonth]
                ?: if (day.dayOfWeek.ordinal < 5 && !BavarianHolidays.isHoliday(day.toString())) listOf("08:00" to "16:30") else emptyList()
            when {
                raw != null -> lines.add(raw)
                bookings.isEmpty() -> lines.add(label)
                else -> bookings.forEachIndexed { i, (s, e) ->
                    val head = if (i == 0) label else "  "
                    val tail = if (i == 0) "  8,00  8,00  0,00  0,00" else ""
                    val gross = (TrackerCalculations.timeToSeconds(e) - TrackerCalculations.timeToSeconds(s)) / 3600.0
                    lines.add("$head  Zeitbuchungen : $kind  $s  $e  ${num(gross)}$tail")
                }
            }
            day = LocalDate.fromEpochDays(day.toEpochDays() + 1)
        }
        if (total != null) lines += listOf("GLZ-Saldo Vorperiode  ${num(total - 1)}", "GLZ-Saldo akt. Periode  1,00", "GLZ-Saldo Gesamt  ${num(total)}")
        if (messages.isNotEmpty()) lines += listOf("Meldungen") + messages
        return lines.joinToString("\n")
    }

    private fun file(name: String, text: String?, size: Long? = 5_000, isPdf: Boolean = true, error: String? = null) =
        BatchFile(name, text, size, isPdf, error)

    private fun analyze(vararg files: BatchFile, state: TrackerState = empty()) = StatementBatch.analyze(files.toList(), state, today)

    private fun codes(issues: List<BatchIssue>) = issues.map { it.code }

    private fun importAll(state: TrackerState, analysis: BatchAnalysis): BatchImportResult {
        val chosen = analysis.reports.filter { it.status != BatchStatus.ERROR }
        return repo.importBatch(state, chosen, chosen.mapNotNull { it.key }.toSet(), today)
    }

    private fun day(state: TrackerState, date: String) = state.dailyRecords[date] ?: emptyList()

    // --- limits ----------------------------------------------------------------------------------------------------

    @Test
    fun atMost36FilesAtOnce() {
        val files = (1..37).map { file("Zeitnachweis_$it.pdf", statement(2031, 3)) }
        val refused = StatementBatch.analyze(files, empty(), today)
        assertEquals(StatementBatch.TOO_MANY_FILES, refused.error)
        assertTrue(refused.reports.isEmpty())
        val ok = StatementBatch.analyze(files.take(36), empty(), today)
        assertNull(ok.error)
        assertEquals(36, ok.reports.size)
    }

    @Test
    fun aFileOver10MbIsNotRead() {
        val limit = StatementBatch.MAX_FILE_BYTES
        assertEquals(listOf("file_too_large"), codes(analyze(file("a.pdf", statement(2031, 3), size = limit + 1)).reports.single().errors))
        assertEquals(BatchStatus.OK, analyze(file("a.pdf", statement(2031, 3), size = limit)).reports.single().status)
        // the size is unknown: the file is read
        assertEquals(BatchStatus.OK, analyze(file("a.pdf", statement(2031, 3), size = null)).reports.single().status)
    }

    @Test
    fun atMost120MonthsAtOnce() {
        val report = analyze(file("a.pdf", statement(2031, 3))).reports.single()
        val result = repo.importBatch(empty(), List(121) { report }, setOf("2031-03"), today)
        assertEquals(StatementBatch.TOO_MANY_MONTHS, result.error)
        assertTrue(result.results.isEmpty())
        assertTrue(result.state.dailyRecords.isEmpty())
    }

    @Test
    fun atMost2000BookingsPerMonth() {
        val sessions = List(2001) { ParsedWorkEntry("2031-03-03", "08:00", "08:01", 0.0, null) }
        assertEquals(listOf("too_many_sessions"), codes(StatementBatch.reviewSessions(2031, 3, sessions, today).first))
    }

    // --- errors per file -------------------------------------------------------------------------------------------

    @Test
    fun everyFileGetsItsOwnResult() {
        val a = analyze(
            file("liste.txt", "x", isPdf = false),
            file("kaputt.pdf", null, error = "damaged"),
            file("notiz.pdf", "Besprechungsnotiz\nkeine Buchungen"),
            file("ohne_monat.pdf", statement(2031, 3, header = false)),
            file("zwei_monate.pdf", statement(2031, 3, endMonth = 4)),
            file("gut.pdf", statement(2031, 5)),
        )
        val byName = a.reports.associateBy { it.filename }
        assertEquals(listOf("not_pdf"), codes(byName.getValue("liste.txt").errors))
        assertEquals(listOf("parse_failed"), codes(byName.getValue("kaputt.pdf").errors))
        assertEquals("damaged", byName.getValue("kaputt.pdf").errors.single().detail)
        assertEquals(listOf("parse_failed"), codes(byName.getValue("notiz.pdf").errors))
        assertEquals(listOf("period_unknown"), codes(byName.getValue("ohne_monat.pdf").errors))
        assertEquals(listOf("period_multi_month"), codes(byName.getValue("zwei_monate.pdf").errors))
        assertEquals(BatchStatus.OK, byName.getValue("gut.pdf").status)
        // sorted by month, files without a month last (by name)
        assertEquals(listOf("zwei_monate.pdf", "gut.pdf", "kaputt.pdf", "liste.txt", "notiz.pdf", "ohne_monat.pdf"), a.reports.map { it.filename })
        // only the good month is imported, the others do not touch the state
        val result = importAll(empty(), a)
        assertEquals(listOf("2031-05"), result.results.filter { it.imported }.map { it.key })
        assertTrue(result.state.dailyRecords.keys.all { it.startsWith("2031-05") })
    }

    @Test
    fun theMonthFromTheFileNameIsAWarning() {
        val r = analyze(file("Zeitnachweis_20310301.pdf", statement(2031, 3, header = false))).reports.single()
        assertEquals("2031-03", r.key)
        assertEquals(listOf("period_from_filename"), codes(r.warnings))
        assertEquals(2031, r.flexBalance?.year)
        assertEquals(3, r.flexBalance?.month)
    }

    @Test
    fun twoFilesForTheSameMonthAreBothErrors() {
        val a = analyze(file("a.pdf", statement(2031, 3)), file("b.pdf", statement(2031, 3, lastDay = 12)), file("c.pdf", statement(2031, 4)))
        val byName = a.reports.associateBy { it.filename }
        assertEquals("duplicate_month", byName.getValue("a.pdf").errors.single().code)
        assertEquals("b.pdf", byName.getValue("a.pdf").errors.single().detail)
        assertEquals("a.pdf", byName.getValue("b.pdf").errors.single().detail)
        assertEquals(BatchStatus.OK, byName.getValue("c.pdf").status)
    }

    @Test
    fun aMonthOrADayInTheFutureIsAnError() {
        // a month after this one: future_month, and every booked day of it is in the future as well (as on the desktop)
        assertEquals(setOf("future_month", "future_date"), codes(analyze(file("a.pdf", statement(2032, 1))).reports.single().errors).toSet())
        assertEquals("future_month", analyze(file("a.pdf", statement(2032, 1))).reports.single().errors.first().code)
        // December 2031 up to the 10th, today is the 6th: the 8th-10th are in the future
        val r = analyze(file("a.pdf", statement(2031, 12, lastDay = 10))).reports.single()
        assertEquals(listOf("future_date|2031-12-08", "future_date|2031-12-09", "future_date|2031-12-10"),
            r.errors.map { "${it.code}|${it.date}" })
    }

    @Test
    fun badBookingsRejectTheMonth() {
        val overlap = analyze(file("a.pdf", statement(2031, 3, special = mapOf(4 to listOf("08:00" to "12:00", "11:00" to "16:00"))))).reports.single()
        assertEquals(listOf("overlap|2031-03-04"), overlap.errors.map { "${it.code}|${it.date}" })
        val sessions = listOf(ParsedWorkEntry("2031-03-04", "16:00", "08:00", 0.0, null), ParsedWorkEntry("2031-03-05", "8h", "16:00", 0.0, null),
            ParsedWorkEntry("2031-02-30", "08:00", "16:00", 0.0, null), ParsedWorkEntry("2031-04-01", "08:00", "16:00", 0.0, null))
        assertEquals(listOf("end_not_after_start", "invalid_time", "invalid_date", "date_outside_month"),
            codes(StatementBatch.reviewSessions(2031, 3, sessions, today).first))
        assertEquals(listOf("no_sessions"), codes(StatementBatch.reviewSessions(2031, 3, emptyList(), today).first))
        assertEquals(listOf("period_unknown"), codes(StatementBatch.reviewSessions(null, null, sessions, today).first))
    }

    @Test
    fun weekendAndLongDaysAreWarningsAndImportedAfterConfirmation() {
        // Sat 8 March 2031 booked; Wed 5 March 07:00-17:45 = 10 h 45 min - 45 min break = 10:00 net (not over 10 h),
        // Thu 6 March 07:00-17:46 = 10:01 net (over 10 h)
        val text = statement(2031, 3, special = mapOf(8 to listOf("09:00" to "12:00"), 5 to listOf("07:00" to "17:45"), 6 to listOf("07:00" to "17:46")))
        val r = analyze(file("a.pdf", text)).reports.single()
        assertEquals(listOf("long_day|2031-03-06", "non_working_day|2031-03-08"), r.warnings.map { "${it.code}|${it.date}" })
        // not confirmed: rejected, nothing changes
        val refused = repo.importBatch(empty(), listOf(r), emptySet(), today)
        assertEquals(listOf(StatementBatch.NEEDS_CONFIRMATION, "long_day", "non_working_day"), refused.results.single().codes)
        assertFalse(refused.results.single().imported)
        assertTrue(refused.state.dailyRecords.isEmpty())
        // confirmed: the whole month, also the Saturday (the single import still refuses a Saturday)
        val done = repo.importBatch(empty(), listOf(r), setOf("2031-03"), today)
        assertTrue(done.results.single().imported)
        assertEquals("09:00", day(done.state, "2031-03-08").single().startTime)
        assertEquals(1, repo.importStatement(empty(), r.entries, null).errors.size)
    }

    // --- order, newer statement, flextime --------------------------------------------------------------------------

    @Test
    fun monthsAreImportedInTheOrderOfTheirPeriodAndTheNewestBalanceWins() {
        val a = analyze(file("okt.pdf", statement(2031, 10, total = 30.0)), file("jul.pdf", statement(2031, 7, total = 5.0)),
            file("sep.pdf", statement(2031, 9, total = 20.0)))
        assertEquals(listOf("2031-07", "2031-09", "2031-10"), a.reports.map { it.key })
        val result = importAll(empty(), a)
        assertEquals(listOf("2031-07", "2031-09", "2031-10"), result.results.map { it.key })
        assertEquals(30.0, result.state.gleitzeitSaldo?.total)
        assertEquals(10, result.state.gleitzeitSaldo?.month)
        assertEquals(listOf(7 to 5.0, 9 to 20.0, 10 to 30.0), result.state.gleitzeitVerlauf.map { it.monat to it.gesamt })
        // the reports in reverse order give the same state
        val reversed = repo.importBatch(empty(), a.reports.reversed(), emptySet(), today)
        assertEquals(result.state.gleitzeitSaldo, reversed.state.gleitzeitSaldo)
        assertEquals(result.state.dailyRecords.mapValues { d -> d.value.map { it.startTime + it.endTime } },
            reversed.state.dailyRecords.mapValues { d -> d.value.map { it.startTime + it.endTime } })
    }

    @Test
    fun anOlderBatchKeepsTheNewerBalance() {
        val november = importAll(empty(), analyze(file("nov.pdf", statement(2031, 11, total = 40.0)))).state
        val after = importAll(november, analyze(file("aug.pdf", statement(2031, 8, total = 12.0)))).state
        assertEquals(40.0, after.gleitzeitSaldo?.total)
        assertEquals(listOf(8, 11), after.gleitzeitVerlauf.map { it.monat })
    }

    @Test
    fun aNewerStatementReplacesTheBookingsOfAnOlderImport() {
        val old = importAll(empty(), analyze(file("alt.pdf", statement(2031, 3, lastDay = 14)))).state
        assertEquals("16:30", day(old, "2031-03-04").single().endTime)
        // the newer statement corrects the 4th and has no booking on the 5th any more (e.g. leave entered later)
        val newer = statement(2031, 3, lastDay = 20, total = 12.0, special = mapOf(4 to listOf("08:00" to "17:15"), 5 to emptyList()))
        val result = importAll(old, analyze(file("neu.pdf", newer)))
        assertTrue(result.results.single().imported)
        assertEquals(listOf("08:00-17:15"), day(result.state, "2031-03-04").map { "${it.startTime}-${it.endTime}" })
        assertTrue(day(result.state, "2031-03-05").isEmpty())
        assertEquals(13, result.results.single().entries)          // the 14 workdays 1-20 March 2031 without the 5th
        assertEquals(12.0, result.state.gleitzeitSaldo?.total)
    }

    // --- own entries -----------------------------------------------------------------------------------------------

    @Test
    fun ownEntriesThatClashRejectTheMonth() {
        val own = repo.addWorkEntry(empty(), "2031-03-04", "09:00", "13:00", 0.0, null, WorkLocations.REMOTE).state!!
        val r = analyze(file("a.pdf", statement(2031, 3)), state = own).reports.single()
        assertEquals(listOf("overlaps_existing|2031-03-04"), r.errors.map { "${it.code}|${it.date}" })
        // passed on anyway: rejected, the state is unchanged
        val result = repo.importBatch(own, listOf(r), setOf("2031-03"), today)
        assertEquals(listOf("overlaps_existing"), result.results.single().codes)
        assertEquals(own, result.state)
    }

    @Test
    fun ownEntriesWithTheSameTimesAreConfirmedOthersStayWithAWarning() {
        var s = repo.addWorkEntry(empty(), "2031-03-04", "08:00", "16:30", 30.0, null, WorkLocations.REMOTE).state!!
        s = repo.addWorkEntry(s, "2031-03-20", "08:00", "12:00", 0.0, null, WorkLocations.REMOTE).state!!
        val r = analyze(file("a.pdf", statement(2031, 3, lastDay = 14)), state = s).reports.single()
        assertEquals(listOf("has_manual_entries"), codes(r.warnings))
        assertEquals("1", r.warnings.single().detail)               // the entry of the 4th is confirmed, not counted
        val result = repo.importBatch(s, listOf(r), setOf("2031-03"), today)
        assertEquals(SOURCE_PDF_IMPORT, day(result.state, "2031-03-04").single().source)
        assertNull(day(result.state, "2031-03-20").single().source)  // the own entry stays
    }

    @Test
    fun aMonthAlreadyInTheHistoryIsAWarning() {
        val s = empty().copy(monatlicheHistorie = listOf(MonthData("März", 2031, 40.0, 160.0, 64.0, 60.0, 150.0)))
        assertEquals(listOf("replaces_history"), codes(analyze(file("a.pdf", statement(2031, 3)), state = s).reports.single().warnings))
    }

    // --- statement check ---------------------------------------------------------------------------------------------

    @Test
    fun theStatementCheckIsStoredPerMonth() {
        val march = statement(2031, 3, rawLines = mapOf(4 to "04 DI  Zeitbuchungen : Anwesend  08:05  :  0,00  8,00  0,00  8,00-  0,00"))
        val april = statement(2031, 4, special = mapOf(2 to listOf("07:00" to "10:00", "13:00" to "17:30")))
        val a = analyze(file("mar.pdf", march), file("apr.pdf", april))
        assertEquals(listOf("2031-03-04|INCOMPLETE_BOOKING"), a.reports[0].findings.map { "${it.date}|${it.code}" })
        assertEquals(listOf("2031-04-02|LONG_GAP"), a.reports[1].findings.map { "${it.date}|${it.code}" })
        val state = importAll(empty(), a).state
        assertEquals(setOf("2031-03", "2031-04"), state.statementChecks.keys)
        assertEquals(listOf("2031-03-04|INCOMPLETE_BOOKING"), state.statementChecks.getValue("2031-03").findings.map { "${it.date}|${it.code}" })
        assertEquals(listOf("2031-04-02|LONG_GAP"), state.statementChecks.getValue("2031-04").findings.map { "${it.date}|${it.code}" })
        assertNotNull(state.statementChecks.getValue("2031-03").keyDate)
    }

    @Test
    fun theSummaryCountsDaysBookingsAndHours() {
        // 3-7 March 2031: five workdays, Monday remote 8.00 h, the others office
        val r = analyze(file("a.pdf", statement(2031, 3, lastDay = 7))).reports.single()
        assertEquals(BatchSummary(5, 5, 5 * 8 * 3600L, 8 * 3600L), r.summary)
        val a = analyze(file("a.pdf", statement(2031, 3, lastDay = 7)), file("b.pdf", null))
        assertEquals(1, a.months)
        assertEquals(5, a.days)
        assertEquals(1, a.errorCount)
        assertEquals(0, a.warningCount)
    }
}
