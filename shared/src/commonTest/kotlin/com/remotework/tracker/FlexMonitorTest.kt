package com.remotework.tracker

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The daily flextime monitor: balance today, plan for the open days, informing the supervisor (no forecast).
 * Same scenarios as the desktop app (tests/test_flex_monitor.py). All values are invented round numbers;
 * March 2026 has no public holiday.
 */
class FlexMonitorTest {
    private val monday = LocalDate(2026, 3, 16)       // open working days from here to 31 March: 12
    private val tol = 1e-9
    private var ids = 0

    private fun entry(day: String, net: Double, source: String? = null, edited: Boolean = false, start: String = "08:00") =
        WorkEntry("e${ids++}", day, start, "16:30", 30.0, 0.0, net, source = source, edited = edited)

    private fun state(
        total: Double? = 30.0, key: String? = "2026-03-13", credited: Map<String, Double> = emptyMap(),
        records: List<WorkEntry> = emptyList(), free: Map<String, String> = emptyMap(),
        verlauf: List<FlexEntry> = emptyList(), year: Int? = 2026, month: Int? = 3, previous: Double? = null,
        withSaldo: Boolean = true
    ) = TrackerState(
        aktuellerMonat = "März", aktuellesJahr = 2026,
        currentMonthData = MonthData("März", 2026, 40.0, 176.0, 70.4, 0.0, 0.0),
        currentQuartal = "Q1/2026",
        dailyRecords = records.groupBy { it.datum },
        sollStundenProTag = 8.0,
        gleitzeitSaldo = if (withSaldo) FlexBalance(previous = previous, total = total, year = year, month = month, keyDate = key, credited = credited) else null,
        gleitzeitVerlauf = verlauf,
        flexFreeDays = free
    )

    /** Plain imports with [net] hours on the ten working days 2-13 March (before the key date). */
    private fun tenDaysOf(net: Double, start: String = "08:00") =
        listOf(2, 3, 4, 5, 6, 9, 10, 11, 12, 13).map { entry("2026-03-${it.toString().padStart(2, '0')}", net, SOURCE_PDF_IMPORT, start = start) }

    private fun compute(s: TrackerState, today: LocalDate = monday) = FlexMonitor.compute(s, today)
    private fun monitor(s: TrackerState, today: LocalDate = monday) = assertNotNull(compute(s, today))

    // ---- the balance today ----

    @Test
    fun withoutAStatementNothingIsMonitored() {
        assertNull(compute(state(withSaldo = false)))
        assertNull(compute(state(total = null)))
        assertNull(compute(state(total = 2.0, key = "kaputt", year = null, month = null)))
    }

    @Test
    fun onlyTheStatement() {
        val m = monitor(state(30.0))
        assertEquals(listOf(30.0, 0.0, 0.0), listOf(m.current, m.sinceStatement, m.corrections))
        assertEquals(FlexStatus.OK, m.status)
        assertEquals(StatementInfo(30.0, "2026-03-13", 2026, 3), m.statement)
    }

    @Test
    fun daysAfterTheKeyDateCountAgainstTheirTarget() {
        val m = monitor(state(30.0, records = listOf(entry("2026-03-16", 6.0), entry("2026-03-16", 4.0))))
        assertEquals(2.0, m.sinceStatement, tol)
        assertEquals(32.0, m.current, tol)
        assertEquals(listOf(FlexChange("2026-03-16", 10.0, 2.0, 8.0, null, FlexChangeKind.AFTER)), m.changes)
    }

    @Test
    fun theTimeSystemCreditsAtMostTenHoursADay() {
        assertEquals(32.0, monitor(state(30.0, records = listOf(entry("2026-03-16", 11.25)))).current, tol)
    }

    @Test
    fun savingALongImportedDayUnchangedAddsNothing() {
        val m = monitor(state(30.0, credited = mapOf("2026-03-12" to 10.0), records = listOf(entry("2026-03-12", 11.25, SOURCE_PDF_IMPORT, edited = true))))
        assertEquals(30.0, m.current, tol)
        assertEquals(0.0, m.corrections, tol)
    }

    @Test
    fun aCorrectedDayCountsOnlyItsDifferenceToTheCreditedTime() {
        // a missing clock-out: the system credited 10 h, the real day had 7 h
        val m = monitor(state(46.0, credited = mapOf("2026-03-11" to 10.0, "2026-03-12" to 8.5), records = listOf(
            entry("2026-03-11", 7.0, SOURCE_PDF_IMPORT, edited = true), entry("2026-03-12", 9.0, SOURCE_PDF_IMPORT))))
        assertEquals(-3.0, m.corrections, tol)
        assertEquals(43.0, m.current, tol)
        assertEquals(listOf(FlexChange("2026-03-11", 7.0, -3.0, null, 10.0, FlexChangeKind.CORRECTION)), m.changes)
    }

    @Test
    fun unchangedImportsAreAlreadyInTheStatement() {
        assertEquals(30.0, monitor(state(30.0, credited = mapOf("2026-03-12" to 8.5), records = listOf(entry("2026-03-12", 9.0, SOURCE_PDF_IMPORT)))).current, tol)
    }

    @Test
    fun aDayEnteredByHandThatTheStatementDidNotCreditCountsFully() {
        assertEquals(34.0, monitor(state(30.0, credited = mapOf("2026-03-10" to 8.0), records = listOf(entry("2026-03-09", 4.0)))).current, tol)
    }

    @Test
    fun withoutCreditedHoursDaysUpToTheKeyDateAreLeftAlone() {
        assertEquals(30.0, monitor(state(30.0, records = listOf(entry("2026-03-09", 4.0)))).current, tol)
    }

    @Test
    fun daysOfAnEarlierMonthAreLeftAlone() {
        assertEquals(30.0, monitor(state(30.0, credited = mapOf("2026-03-10" to 8.0), records = listOf(entry("2026-02-27", 4.0)))).current, tol)
    }

    @Test
    fun aStatementWithoutKeyDateCoversItsWholeMonth() {
        val m = monitor(state(30.0, key = null, month = 2, records = listOf(entry("2026-03-02", 9.0))))
        assertEquals("2026-02-28", m.statement.keyDate)
        assertEquals(31.0, m.current, tol)
    }

    @Test
    fun flextimeDaysBeforeTodayCostTheirTargetAndLeaveIsNeutral() {
        val m = monitor(state(30.0, key = "2026-03-10", free = mapOf("2026-03-11" to FlexMonitor.FLEX_DAY, "2026-03-12" to FlexMonitor.LEAVE)))
        assertEquals(-8.0, m.flexDaysTaken, tol)
        assertEquals(22.0, m.current, tol)
        assertEquals(listOf("2026-03-13"), m.unrecordedDays)
    }

    @Test
    fun above40HoursIsRedFrom35HoursYellow() {
        val cases = listOf(35.0 to FlexStatus.OK, 35.01 to FlexStatus.YELLOW_POS, 40.0 to FlexStatus.YELLOW_POS,
            40.01 to FlexStatus.RED_POS, 61.0 to FlexStatus.RED_POS)
        for ((balance, status) in cases) {
            val m = monitor(state(balance))
            assertEquals(status, m.status, "balance $balance")
            assertEquals(maxOf(0.0, balance - 40.0), m.overBy, 1e-6)
        }
    }

    // ---- the plan for the end of the month ----

    @Test
    fun openDaysAreTheWorkingDaysFromTodayWithoutAnEntry() {
        val days = monitor(state(30.0, records = listOf(entry("2026-03-16", 8.0)))).plan.days.map { it.datum }
        assertEquals("2026-03-17", days.first())
        assertEquals("2026-03-31", days.last())
        assertEquals(11, days.size)
        assertFalse("2026-03-21" in days)                                   // a Saturday
    }

    @Test
    fun longDaysBeforeTheKeyDateChangeNothing() {
        assertEquals(30.0, monitor(state(30.0, records = tenDaysOf(9.0))).current, tol)
    }

    @Test
    fun thePlanUsesTheUsualStart() {
        val m = monitor(state(30.0, records = tenDaysOf(8.0, start = "07:30")))
        assertEquals("07:30", m.usualStart)
        assertEquals("07:30", m.plan.days.first().start)
    }

    @Test
    fun thePlanSpreadsTheRoomUpToTheLimit() {
        val m = monitor(state(30.0))
        assertEquals(10.0, m.plan.room, tol)
        assertTrue(m.plan.reachable)
        val day = m.plan.days.first()
        assertEquals(listOf(8.83, 0.83), listOf(day.maxNet, day.delta))
        assertEquals("08:00" to "17:20", day.start to day.latestEnd)
        assertEquals(40.0, m.plan.endBalance, tol)
    }

    @Test
    fun aboveTheLimitThePlanReducesTheDays() {
        val m = monitor(state(42.4))
        assertEquals(-2.4, m.plan.room, tol)
        assertTrue(m.plan.days.all { it.maxNet == 7.8 && it.delta == -0.2 })
        assertEquals(40.0, m.plan.endBalance, tol)
        assertTrue(m.plan.reachable)
        assertEquals(FlexDaysAlternative(2.4, 1, true, 34.4), m.plan.flexDays)
    }

    @Test
    fun noDayIsPlannedLongerThanTenHours() {
        val m = monitor(state(0.0))
        assertEquals(setOf(10.0), m.plan.days.map { it.maxNet }.toSet())
        assertEquals(24.0, m.plan.endBalance, tol)
    }

    @Test
    fun whenWorkingDaysAreNotEnoughThePlanSaysSo() {
        val m = monitor(state(140.0))
        assertFalse(m.plan.reachable)
        assertEquals(44.0, m.plan.endBalance, tol)
        assertEquals(FlexDaysAlternative(100.0, 13, false, 36.0), m.plan.flexDays)
        assertTrue(m.mustInform)
    }

    @Test
    fun aPlannedFlextimeDayLowersTheEndOfTheMonth() {
        val m = monitor(state(42.0, free = mapOf("2026-03-20" to FlexMonitor.FLEX_DAY, "2026-03-23" to FlexMonitor.LEAVE)))
        assertEquals(listOf(PlannedFreeDay("2026-03-20", FlexMonitor.FLEX_DAY, 8.0), PlannedFreeDay("2026-03-23", FlexMonitor.LEAVE, 8.0)), m.plan.plannedFree)
        assertEquals(10, m.plan.days.size)
        assertEquals(34.0, m.endIfTarget, tol)
        assertTrue(m.mustInform)                                            // 42 h today
    }

    @Test
    fun noOpenDayLeft() {
        val m = monitor(state(30.0, key = "2026-03-31"), LocalDate(2026, 3, 31))
        assertTrue(m.plan.days.isEmpty())
        assertTrue(m.plan.reachable)
    }

    @Test
    fun theTargetOfEveryDayOfTheMonthIsThereForTheEntryPreview() {
        val m = monitor(state(30.0))
        assertEquals(31, m.targetByDay.size)
        assertEquals(8.0, m.targetByDay["2026-03-16"])
        assertEquals(0.0, m.targetByDay["2026-03-21"])
    }

    @Test
    fun theLatestTimeToLeaveIncludesTheBreak() {
        val cases = listOf(
            Triple("08:00", 8.0, "16:30"), Triple("08:00", 6.0, "14:30"), Triple("08:00", 6.25, "14:45"),
            Triple("08:00", 9.0, "17:45"), Triple("08:00", 9.25, "18:00"), Triple("08:00", 5.0, "13:00"),
            Triple("08:00", 0.0, "08:00"), Triple("09:00", 12.0, "20:00"), Triple("kaputt", 8.0, null)
        )
        for ((start, net, end) in cases) assertEquals(end, FlexMonitor.latestEnd(start, net), "$start $net")
    }

    // ---- informing the supervisor ----

    @Test
    fun belowAndAtTheLimitNoOneHasToBeInformed() {
        assertFalse(monitor(state(39.99)).mustInform)
        val m = monitor(state(40.0))
        assertFalse(m.mustInform)
        assertNull(m.previousOver)
    }

    @Test
    fun reallyAboveTheLimitTheSupervisorMustBeInformed() {
        val m = monitor(state(40.01, free = mapOf("2026-03-20" to FlexMonitor.FLEX_DAY)))
        assertTrue(m.mustInform)
        assertTrue(m.endIfTarget < 40)                                      // even with a flextime day planned
    }

    @Test
    fun theLastMonthEndedAboveTheLimit() {
        val m = monitor(state(30.0, verlauf = listOf(FlexEntry(2026, 2, gesamt = 41.0))))
        assertEquals(PreviousOver(2026, 2, 41.0), m.previousOver)
    }

    @Test
    fun theLastMonthEndAlsoComesFromThePreviousPeriodOfThisMonthsStatement() {
        assertEquals(PreviousOver(2026, 2, 40.5), monitor(state(30.0, previous = 40.5)).previousOver)
        assertNull(monitor(state(30.0, previous = 40.0)).previousOver)
    }

    @Test
    fun inJanuaryTheLastMonthIsDecember() {
        val m = monitor(state(30.0, verlauf = listOf(FlexEntry(2025, 12, gesamt = 41.0)), year = 2026, month = 1, key = "2026-01-09"), LocalDate(2026, 1, 12))
        assertEquals(PreviousOver(2025, 12, 41.0), m.previousOver)
    }

    @Test
    fun anOlderMonthAboveTheLimitIsHistory() {
        val m = monitor(state(30.0, verlauf = listOf(FlexEntry(2026, 1, gesamt = 45.0), FlexEntry(2026, 2, gesamt = 39.0))))
        assertNull(m.previousOver)
    }

    // ---- robustness ----

    @Test
    fun brokenFreeDaysAreIgnored() {
        for (free in listOf(mapOf("kaputt" to FlexMonitor.FLEX_DAY), mapOf("2026-03-20" to "holiday"), mapOf("2026-03-20" to ""))) {
            assertTrue(monitor(state(30.0, free = free)).plan.plannedFree.isEmpty())
        }
    }

    @Test
    fun brokenRecordsAndCreditedHoursAreIgnored() {
        assertEquals(30.0, monitor(state(30.0, records = listOf(entry("kaputt", 9.0)))).current, tol)
        assertNotNull(compute(state(30.0, credited = mapOf("kaputt" to 1.0, "2026-03-11" to Double.NaN), records = listOf(entry("2026-03-11", 6.0)))))
    }

    // ---- above 60 h and below -40 h / -60 h ----

    @Test
    fun aboveSixtyTheHoursAboveAreNamed() {
        assertNull(monitor(state(59.0)).capInfo)
        assertNull(monitor(state(60.0)).capInfo)
        val m = monitor(state(62.0))
        assertEquals(CapInfo(2.0), m.capInfo)
        assertEquals(FlexStatus.RED_POS, m.status)
        assertTrue(m.mustInform)
    }

    @Test
    fun belowMinusFortyIsYellowWithTheHoursToMakeUp() {
        assertNull(monitor(state(-40.0)).negative)
        val m = monitor(state(-46.0))                                       // 12 open days
        assertEquals(FlexStatus.YELLOW_NEG, m.status)
        assertEquals(NegativeInfo(FlexStatus.YELLOW_NEG, 6.0, 0.5, true), m.negative)
    }

    @Test
    fun belowMinusSixtyIsRed() {
        val n = assertNotNull(monitor(state(-61.0)).negative)
        assertEquals(FlexStatus.RED_NEG, n.status)
        assertEquals(21.0, n.need, tol)
    }

    @Test
    fun tooFarBelowToMakeUpThisMonth() {
        val n = assertNotNull(monitor(state(-80.0)).negative)              // 12 days x 2 h at most
        assertEquals(40.0, n.need, tol)
        assertFalse(n.reachable)
    }

    @Test
    fun anOldStatementIsNamed() {
        val m = monitor(state(30.0, key = "2026-02-10", month = 2), monday)
        assertEquals(34, m.statementAgeDays)
        assertTrue(m.oldStatement)
        assertFalse(monitor(state(30.0)).oldStatement)
    }

    // ---- closing a month, statement order, reset ----

    @Test
    fun withoutABalanceNothingIsCarried() {
        assertNull(FlexMonitor.foldMonth(state(withSaldo = false), 2026, 3).second)
    }

    @Test
    fun aMonthBeforeTheStatementIsNotCarried() {
        val s = state(30.0, records = listOf(entry("2026-02-27", 9.0)))
        val (folded, added) = FlexMonitor.foldMonth(s, 2026, 2)
        assertNull(added)
        assertNull(folded.gleitzeitSaldo!!.carried)
    }

    @Test
    fun theBalanceIsTheSameBeforeAndAfterClosing() {
        val s = state(30.0, key = "2026-03-10", credited = mapOf("2026-03-09" to 8.0),
            records = listOf(entry("2026-03-09", 6.0, SOURCE_PDF_IMPORT, edited = true), entry("2026-03-11", 9.0)),
            free = mapOf("2026-03-12" to FlexMonitor.FLEX_DAY, "2026-04-01" to FlexMonitor.LEAVE))
        val before = monitor(s).current
        val (folded, added) = FlexMonitor.foldMonth(s, 2026, 3)
        assertEquals(-9.0, added!!, tol)                                    // -2 correction, +1 day, -8 flextime day
        val after = monitor(folded.copy(dailyRecords = emptyMap()))
        assertEquals(21.0, before, tol)
        assertEquals(before, after.current, tol)
        assertEquals(mapOf("2026-04-01" to FlexMonitor.LEAVE), folded.flexFreeDays)
        assertEquals("2026-03-31", after.countedUntil)
        assertTrue(after.credited.isEmpty())                                // no correction preview after closing
    }

    @Test
    fun closingTheNextEmptyMonthChangesNothing() {
        val s = state(30.0, key = "2026-03-10", records = listOf(entry("2026-03-11", 10.0)))
        val march = FlexMonitor.foldMonth(s, 2026, 3).first.copy(dailyRecords = emptyMap())
        val (april, added) = FlexMonitor.foldMonth(march, 2026, 4)
        assertEquals(0.0, added!!, tol)
        assertEquals(2.0, april.gleitzeitSaldo!!.carried!!, tol)
        assertEquals("2026-04-30", april.gleitzeitSaldo!!.carriedUntil)
        assertEquals(32.0, monitor(april, LocalDate(2026, 5, 4)).current, tol)
    }

    @Test
    fun statementOrder() {
        assertEquals(Triple(0, 0, ""), FlexMonitor.statementOrder(null))
        assertEquals(Triple(2026, 3, ""), FlexMonitor.statementOrder(FlexBalance(year = 2026, month = 3)))
        assertEquals(Triple(2026, 3, "2026-03-10"), FlexMonitor.statementOrder(FlexBalance(year = 2026, month = 3, keyDate = "2026-03-10")))
        assertEquals(Triple(0, 0, ""), FlexMonitor.statementOrder(FlexBalance(keyDate = "kaputt")))
        assertTrue(FlexMonitor.isNotOlder(FlexBalance(year = 2026, month = 3, keyDate = "2026-03-10"), FlexBalance(year = 2026, month = 3)))
        assertFalse(FlexMonitor.isNotOlder(FlexBalance(year = 2026, month = 3, keyDate = "2026-03-06"), FlexBalance(year = 2026, month = 3, keyDate = "2026-03-10")))
        assertFalse(FlexMonitor.isNotOlder(FlexBalance(year = 2026, month = 2, keyDate = "2026-02-27"), FlexBalance(year = 2026, month = 3)))
    }

    @Test
    fun resetForgetsBalanceAndFreeDaysButNotTheTrend() {
        val s = FlexMonitor.reset(state(30.0, free = mapOf("2026-03-20" to FlexMonitor.LEAVE), verlauf = listOf(FlexEntry(2026, 2, gesamt = 10.0))))
        assertNull(s.gleitzeitSaldo)
        assertTrue(s.flexFreeDays.isEmpty())
        assertEquals(1, s.gleitzeitVerlauf.size)
        assertNull(compute(s))
    }

    // ---- marking free days ----

    @Test
    fun markingFreeDays() {
        var s = state(30.0, key = "2026-03-10")
        s = FlexMonitor.setFreeDay(s, "2026-03-11", FlexMonitor.FLEX_DAY).state!!
        assertEquals(22.0, monitor(s).current, tol)
        s = FlexMonitor.setFreeDay(s, "2026-03-12", FlexMonitor.LEAVE).state!!
        s = FlexMonitor.setFreeDay(s, "2026-03-11", "work").state!!
        assertEquals(30.0, monitor(s).current, tol)
        assertEquals(mapOf("2026-03-12" to FlexMonitor.LEAVE), s.flexFreeDays)
        s = FlexMonitor.setFreeDay(s, "2026-03-12", null).state!!
        assertTrue(s.flexFreeDays.isEmpty())
    }

    @Test
    fun invalidFreeDaysAreRejected() {
        val s = state(30.0)
        assertNotNull(FlexMonitor.setFreeDay(s, "kaputt", FlexMonitor.LEAVE).error)
        assertNotNull(FlexMonitor.setFreeDay(s, "2026-03-14", FlexMonitor.LEAVE).error)      // a Saturday
        assertNotNull(FlexMonitor.setFreeDay(s, "2026-03-11", "holiday").error)
    }

    // ---- what an entry does to the balance ----

    @Test
    fun theMonitorCarriesWhatThePreviewNeeds() {
        val m = monitor(state(30.0, credited = mapOf("2026-03-12" to 8.5)))
        assertEquals("2026-03-13", m.countedUntil)
        assertEquals("2026-03", m.statementMonth)
        assertEquals(mapOf("2026-03-12" to 8.5), m.credited)
    }

    @Test
    fun aDayAtExactlyItsTargetChangesNothingAndSaysSo() {
        val s = state(39.0, key = "2026-03-10")
        val p = assertNotNull(FlexMonitor.previewEntry(s, monitor(s), "2026-03-11", 8.0))
        assertEquals(0.0, p.change, tol)
        assertEquals(39.0, p.after, tol)
        assertTrue(p.counted)
        assertEquals(FlexChangeKind.AFTER to 8.0, p.basisKind to p.basis)
        assertFalse(FlexMonitor.needsConfirmation(p))
    }

    @Test
    fun aPreviewAboveTheLimitAsksFirst() {
        val s = state(39.0, key = "2026-03-10")
        val p = assertNotNull(FlexMonitor.previewEntry(s, monitor(s), "2026-03-11", 10.25))
        assertEquals(41.0, p.after, tol)                                    // 10.25 h, credited 10 h: +2
        assertTrue(FlexMonitor.needsConfirmation(p))
    }

    @Test
    fun correctingAnImportedDayPreviewsTheDifferenceToTheCreditedHours() {
        val imported = entry("2026-03-10", 9.25, SOURCE_PDF_IMPORT)
        val s = state(39.0, key = "2026-03-10", credited = mapOf("2026-03-10" to 10.0), records = listOf(imported))
        val p = assertNotNull(FlexMonitor.previewEntry(s, monitor(s), "2026-03-10", 6.5, editingId = imported.id))
        assertEquals(-3.5, p.change, tol)
        assertEquals(FlexChangeKind.CORRECTION to 10.0, p.basisKind to p.basis)
        assertFalse(FlexMonitor.needsConfirmation(p))
    }

    @Test
    fun aDayInTheStatementWithoutCreditedHoursIsNotCountedAgain() {
        val s = state(30.0)
        val p = assertNotNull(FlexMonitor.previewEntry(s, monitor(s), "2026-03-09", 9.0))
        assertEquals(0.0, p.change, tol)
        assertFalse(p.counted)
    }

    @Test
    fun movingAnEntryToAnotherDayCountsBothDays() {
        val e = entry("2026-03-16", 9.0)
        val s = state(30.0, records = listOf(e))
        val m = monitor(s)
        assertEquals(31.0, m.current, tol)
        val p = assertNotNull(FlexMonitor.previewEntry(s, m, "2026-03-17", 10.0, editingId = e.id))
        assertEquals(1.0, p.change, tol)                                    // +2 on the new day, -1 on the old one
        assertEquals(32.0, p.after, tol)
    }

    @Test
    fun withoutAMonitorThereIsNoPreview() {
        assertNull(FlexMonitor.previewEntry(state(withSaldo = false), null, "2026-03-11", 8.0))
        assertFalse(FlexMonitor.needsConfirmation(null))
    }

    // ---- reading key date and credited hours from a statement ----

    @Test
    fun keyDate() {
        val cases = listOf(
            "Monthly Overview for Key Date 20.03.2031" to "2031-03-20",
            "Monatsübersicht zum Stichtag 05.07.2031" to "2031-07-05",
            "could only be correctly evaluated up to and including 14.02.2031." to "2031-02-14",
            "bis einschließlich 01.12.2031 ausgewertet" to "2031-12-01",
            "Key Date 31.02.2031" to null, "no date here" to null
        )
        for ((text, iso) in cases) assertEquals(iso, SapTimeStatementParser.parseKeyDate(text), text)
    }

    @Test
    fun creditedHoursOfADayLine() {
        val cases = listOf(
            "02 MO  Time Postings : Remote Work  08:00  17:00  9,00  8,00  8,50  0,50  0,00 ZA01" to 8.5,
            "25 WE  Time Postings : At work  08:00  :  0,00  8,00  10,00  2,00  0,00 ZA01" to 10.0,
            "20 FR  Leave  08:00  16:30  8,00  8,00  8,00  0,00  0,00 ZA01" to 8.0,
            "11 WE  Time Postings : Remote Work  08:00  15:30  7,50  8,00  7,00  1,00-  0,00 ZA01" to 7.0,
            "01 SU  Public holiday" to null,
            "Time Postings : At work  11:30  16:00  4,50" to null
        )
        for ((line, hours) in cases) assertEquals(hours, SapTimeStatementParser.creditedHours(line), line)
    }

    @Test
    fun aStatementCarriesKeyDateAndCreditedHours() {
        val text = listOf(
            "TimeStatement", "from 01.03.2031 to 20.03.2031",
            "03 MO  Time Postings : Remote Work  08:00  17:00  9,00  8,00  8,50  0,50  0,00 ZA01",
            "04 TU  Time Postings : At work  08:00  :  0,00  8,00  10,00  2,00  0,00 ZA01",
            "Monthly Overview for Key Date 04.03.2031",
            "Flex. Bal. Prev. Period  30,00", "Flextime Bal. Curr. Period  2,50", "Flextime Balance Total  32,50"
        ).joinToString("\n")
        val flex = assertNotNull(SapTimeStatementParser.parseFlexBalance(text))
        assertEquals("2031-03-04", flex.keyDate)
        assertEquals(mapOf("2031-03-03" to 8.5, "2031-03-04" to 10.0), flex.credited)
        assertEquals(Triple(30.0, 2.5, 32.5), Triple(flex.previous, flex.current, flex.total))
    }
}
