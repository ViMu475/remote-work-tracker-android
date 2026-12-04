package com.remotework.tracker

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Exact calculation to the second (release 1.3.1): durations, sums and balances are added up in whole seconds and
 * only rounded for display. All values are invented. The typical day of these tests: 08:00-16:20 with a 30 min break
 * = 7 h 50 min = 28200 s = 7.8333 h, shown as 7.83 h; added up as 7.83 h it loses 12 s a day.
 * March 2026 has no public holiday: 22 working days (176 h at 8 h a day).
 */
class ExactTimeTest {
    private val day = 28200L                                   // 7 h 50 min
    private val dayHours = TimeExact.hours(day)

    private val marchWorkdays = listOf(2, 3, 4, 5, 6, 9, 10, 11, 12, 13, 16, 17, 18, 19, 20, 23, 24, 25, 26, 27, 30, 31)
        .map { "2026-03-" + it.toString().padStart(2, '0') }

    private fun entry(datum: String, start: String = "08:00", end: String = "16:20", pause: Double = 30.0,
                      remote: Double? = null, source: String? = null, edited: Boolean = false): WorkEntry {
        val net = TrackerCalculations.calculateNetHours(start, end, pause).netHours
        return WorkEntry("$datum|$start", datum, start, end, pause, remote ?: net, net, source = source, edited = edited)
    }

    private fun state(entries: List<WorkEntry>, saldo: FlexBalance? = null, perDay: Double = 8.0) = TrackerState(
        aktuellerMonat = "März", aktuellesJahr = 2026,
        currentMonthData = MonthData("März", 2026, 40.0, 176.0, 70.4, 0.0, 0.0),
        currentQuartal = "Q1/2026",
        dailyRecords = entries.groupBy { it.datum },
        sollStundenProTag = perDay,
        gleitzeitSaldo = saldo
    )

    // ---- the helper ----

    @Test
    fun secondsOfHoursMinutesAndClockTimes() {
        assertEquals(149400L, TimeExact.seconds(41.50))              // statement value with two decimals
        assertEquals(-48600L, TimeExact.seconds(-13.50))
        assertEquals(36L, TimeExact.seconds(0.01))
        assertEquals(day, TimeExact.seconds(7.833333333333333))      // as stored by older versions
        assertEquals(day, TimeExact.seconds(dayHours))
        assertEquals(0L, TimeExact.seconds(Double.NaN))
        assertEquals(0L, TimeExact.seconds(null))
        assertEquals(450L, TimeExact.minuteSeconds(7.5))             // minute fractions
        assertEquals(435L, TimeExact.minuteSeconds(7.25))
        assertEquals(30600L, TimeExact.clockSeconds("8:30"))
        assertNull(TimeExact.clockSeconds("kaputt"))
        assertEquals(day, TimeExact.netSeconds("08:00", "16:20", 30.0))
        assertEquals(2 * 3600L - 450L, TimeExact.netSeconds("23:00", "01:00", 7.5))   // over midnight
    }

    @Test
    fun entrySecondsFollowStartEndAndBreak() {
        val e = WorkEntry("a", "2026-03-02", "08:00", "16:20", 30.0, 7.83, 7.83)
        assertEquals(day, TimeExact.entryNetSeconds(e))                 // 7.83 h stored rounded: 12 s off the times
        assertEquals(day, TimeExact.entryRemoteSeconds(e))
        assertEquals(3 * 3600L, TimeExact.entryRemoteSeconds(e.copy(remoteStundenHeute = 3.0)))     // a mixed day
        assertEquals(5 * 3600L, TimeExact.entryNetSeconds(e.copy(totalStundenHeute = 5.0)))        // stored hours win
        assertEquals(149400L, TimeExact.statementSeconds(41.50))
        assertEquals(-36L, TimeExact.statementSeconds(-0.01))
        assertEquals(149400L, TimeExact.statementSeconds(41.4999))     // a statement figure is taken to the hundredth
    }

    @Test
    fun roundingOnlyForDisplayHalfAwayFromZero() {
        assertEquals(7.83, TimeExact.round2(day))
        assertEquals(0.01, TimeExact.round2(18L))                    // 0.005 h
        assertEquals(0.0, TimeExact.round2(17L))
        assertEquals(-0.01, TimeExact.round2(-18L))
        assertEquals(-3.67, TimeExact.round2(-13200L))               // -3 h 40 min
        assertEquals(41.5, TimeExact.round2(41.5))
    }

    @Test
    fun netHoursOfAnEntryAreWholeSeconds() {
        val r = TrackerCalculations.calculateNetHours("08:00", "16:20", 30.0)
        assertEquals(day, r.netSeconds)
        assertEquals(dayHours, r.netHours)
        // a break with a minute fraction stays exact
        assertEquals(8 * 3600L + 20 * 60 - 450, TrackerCalculations.calculateNetHours("08:00", "16:20", 7.5).netSeconds)
    }

    // ---- month analysis: each day at statement resolution (0.01 h), the columns add up ----

    @Test
    fun monthAnalysisAddsUpTheDaysAtStatementResolution() {
        val today = LocalDate(2026, 4, 10)
        val a = Flextime.analyzeMonth(state(marchWorkdays.map { entry(it) }), 2026, 3, today)
        assertEquals(22, a.totals.daysWorked)
        // the time system credits 7.83 h a day: 22 x 7.83 h = 172.26 h (the analysis matches the statement day by day)
        assertEquals(172.26, a.totals.net)
        assertEquals(172.26, a.totals.remote)
        assertEquals(176.0, a.totals.soll)
        assertEquals(-3.74, a.totals.deltaCalc)
        assertEquals(-3.74, a.days.last().balance)
        assertEquals(7.83, a.totals.avgNet)
        assertEquals(22 * 783 * 36L, a.totals.netSeconds)
        assertEquals(22 * 783 * 36L - 176 * 3600L, a.totals.deltaSeconds)
        // first week 2-6 March: 5 x 7.83 h = 39.15 h
        assertEquals(39.15, a.weeks.first().net)
        assertEquals(-0.85, a.weeks.first().delta)
    }

    @Test
    fun differenceToTheStatementUsesTheDayValues() {
        val today = LocalDate(2026, 4, 10)
        val agrees = state(marchWorkdays.map { entry(it) }).copy(gleitzeitVerlauf = listOf(FlexEntry(2026, 3, 10.0, -3.74, 6.26)))
        assertEquals(0.0, Flextime.analyzeMonth(agrees, 2026, 3, today).difference)
        // a statement 0.07 h above the day values shows that difference
        val off = state(marchWorkdays.map { entry(it) }).copy(gleitzeitVerlauf = listOf(FlexEntry(2026, 3, 10.0, -3.67, 6.33)))
        assertEquals(0.07, Flextime.analyzeMonth(off, 2026, 3, today).difference)
    }

    @Test
    fun thirtyOneDaysInARowIncludingWeekends() {
        val all = (1..31).map { "2026-03-" + it.toString().padStart(2, '0') }
        val a = Flextime.analyzeMonth(state(all.map { entry(it) }), 2026, 3, LocalDate(2026, 4, 1))
        assertEquals(31 * 783 * 36L, a.totals.netSeconds)
        assertEquals(242.73, a.totals.net)                       // 31 x 7.83 h
        assertEquals(9, a.totals.nonWorkingDays)
    }

    // ---- target hours ----

    @Test
    fun targetHoursOfAMonthAreExact() {
        // 22 x 7.7 h = 169.4 h (adding Doubles gave 169.39999999999998)
        assertEquals(169.4, TrackerCalculations.calculateSollStundenMonth(2026, 3, 7.7))
        assertEquals(22 * 27720L, TrackerCalculations.sollSecondsMonth(2026, 3, 7.7))
        // December: 24th off, 31st half a day
        assertEquals(156.0, TrackerCalculations.calculateSollStundenMonth(2025, 12, 8.0))
    }

    // ---- flextime balance ----

    private fun balanceAtNewYear(total: Double) = FlexBalance(total = total, year = 2025, month = 12, keyDate = "2025-12-31")

    @Test
    fun carriedHoursOfClosedMonthsDoNotLoseSeconds() {
        // one day a month with 8 h 20 min net: +20 min each, three months = +1 h exactly
        var s = state(listOf("2026-01-07", "2026-02-04", "2026-03-11").map { entry(it, end = "16:50") }, balanceAtNewYear(10.0))
        for (month in 1..3) {
            val (next, added) = FlexMonitor.foldMonth(s, 2026, month)
            assertEquals(0.33, added)
            s = next
        }
        assertEquals(3600L, TimeExact.seconds(s.gleitzeitSaldo!!.carried))     // r2 per month gave 0.99 h
        val m = assertNotNull(FlexMonitor.compute(s, LocalDate(2026, 4, 1)))
        assertEquals(11.0, m.current)
        assertEquals(1.0, m.carried)
    }

    @Test
    fun balanceSinceTheStatementInSeconds() {
        // 3 days after the key date with 7 h 50 min: -10 min each = -30 min
        val s = state(listOf("2026-03-16", "2026-03-17", "2026-03-18").map { entry(it) },
            FlexBalance(total = 41.50, year = 2026, month = 3, keyDate = "2026-03-13"))
        val m = assertNotNull(FlexMonitor.compute(s, LocalDate(2026, 3, 19)))
        assertEquals(41.0, m.current)
        assertEquals(-0.5, m.sinceStatement)
        assertEquals(listOf(-0.17, -0.17, -0.17), m.changes.map { it.delta })   // shown per day, not added up
        assertTrue(m.mustInform)
    }

    @Test
    fun negativeBalance() {
        val s = state(listOf("2026-03-16", "2026-03-17", "2026-03-18").map { entry(it) },
            FlexBalance(total = -45.50, year = 2026, month = 3, keyDate = "2026-03-13"))
        val m = assertNotNull(FlexMonitor.compute(s, LocalDate(2026, 3, 19)))
        assertEquals(-46.0, m.current)
        assertEquals(FlexStatus.YELLOW_NEG, m.status)
        val n = assertNotNull(m.negative)
        assertTrue(n.need > 0)
    }

    @Test
    fun aDayExactlyAtTheLimitIsNotAbove() {
        // 40.00 h from the statement plus three days at exactly 8 h: still 40 h, not above
        val s = state(listOf("2026-03-16", "2026-03-17", "2026-03-18").map { entry(it, end = "16:30") },
            FlexBalance(total = 40.0, year = 2026, month = 3, keyDate = "2026-03-13"))
        val m = assertNotNull(FlexMonitor.compute(s, LocalDate(2026, 3, 19)))
        assertEquals(40.0, m.current)
        assertTrue(!m.mustInform)
        assertEquals(FlexStatus.YELLOW_POS, m.status)
    }

    @Test
    fun statementHoursWithTwoDecimalsAreNotACorrection() {
        // the statement credits 7.83 h for 7 h 50 min (12 s less): a day changed by hand with the same times adds nothing
        val credited = mapOf("2026-03-02" to 7.83, "2026-03-03" to 7.80)
        val entries = listOf(
            entry("2026-03-02", source = SOURCE_PDF_IMPORT, edited = true),
            entry("2026-03-03", source = SOURCE_PDF_IMPORT, edited = true)     // credited 7.80 h: 2 min more
        )
        val s = state(entries, FlexBalance(total = 12.25, year = 2026, month = 3, keyDate = "2026-03-13", credited = credited))
        val m = assertNotNull(FlexMonitor.compute(s, LocalDate(2026, 3, 16)))
        assertEquals(listOf("2026-03-03"), m.changes.map { it.datum })
        assertEquals(0.03, m.corrections)
        assertEquals(12.28, m.current)                           // 12.25 h + 2 min
    }

    @Test
    fun entryPreviewAtTheLimitToTheSecond() {
        val s = state(emptyList(), FlexBalance(total = 40.0, year = 2026, month = 3, keyDate = "2026-03-13"))
        val m = assertNotNull(FlexMonitor.compute(s, LocalDate(2026, 3, 16)))
        val exact = assertNotNull(FlexMonitor.previewEntry(s, m, "2026-03-16", 8.0))
        assertEquals(40.0, exact.after)
        assertTrue(!FlexMonitor.needsConfirmation(exact))
        // 7.5 min break instead of 8 min: 30 s above the limit
        val net = TrackerCalculations.calculateNetHours("08:00", "16:08", 7.5).netHours
        val over = assertNotNull(FlexMonitor.previewEntry(s, m, "2026-03-16", net))
        assertEquals(144030L, over.afterSeconds)
        assertEquals(40.01, over.after)
        assertTrue(FlexMonitor.needsConfirmation(over))
    }

    // ---- the plan to the end of the month ----

    @Test
    fun latestEndNeverExceedsTheNetHoursBySeconds() {
        // 7 h 59 min 30 s net: leaving at 16:30 would be 8 h net, 30 s too much (rounding to minutes allowed it)
        assertEquals("16:29", FlexMonitor.latestEnd("08:00", TimeExact.hours(28770)))
        assertEquals("16:30", FlexMonitor.latestEnd("08:00", 8.0))
        assertEquals("16:20", FlexMonitor.latestEnd("08:00", dayHours))
    }

    @Test
    fun planReachesTheLimitAndNotMore() {
        val s = state(emptyList(), FlexBalance(total = 38.0, year = 2026, month = 3, keyDate = "2026-03-13"))
        val m = assertNotNull(FlexMonitor.compute(s, LocalDate(2026, 3, 16)))
        // 2 h room over 12 open days = 10 min a day
        assertEquals(12, m.plan.days.size)
        assertEquals(2.0, m.plan.room)
        assertEquals(40.0, m.plan.endBalance)
        assertTrue(m.plan.reachable)
        assertEquals("16:40", m.plan.days.first().latestEnd)
    }

    // ---- quarterly report ----

    private fun month(name: String, remote: Double, max: Double, soll: Double = 176.0) =
        MonthData(name, 2026, 40.0, soll, max, remote, remote)

    @Test
    fun aMonthExactlyAtTheLimitIsNotOver() {
        // 22 days x 3.2 h remote added as Doubles = 70.40000000000002 (older versions stored that)
        val noisy = (1..22).fold(0.0) { acc, _ -> acc + 3.2 }
        assertTrue(noisy > 70.4)
        assertTrue(!FinalReport.isOverQuota(month("Januar", noisy, 70.4)))
        assertEquals(FinalReport.Rating.TIGHT, FinalReport.rate(noisy, 70.4))
    }

    @Test
    fun threeMonthsAddUpInSeconds() {
        val r = FinalReport.build(listOf(
            month("Januar", 22 * dayHours, 70.4), month("Februar", 20 * dayHours, 64.0, 160.0), month("März", 22 * dayHours, 70.4)
        ))
        val q = r.quarters.single()
        assertEquals(64 * day, TimeExact.seconds(q.remote))       // 501 h 20 min
        assertEquals(501.33, TimeExact.round2(q.remote))
        assertEquals(204.8, q.maxRemote)
        assertEquals(FinalReport.Rating.EXCEEDED, q.rating)
    }

    @Test
    fun quarterFlexChangeAddsStatementValuesExactly() {
        val r = FinalReport.build(listOf(month("Januar", 1.0, 70.4), month("Februar", 1.0, 64.0), month("März", 1.0, 70.4)),
            listOf(FlexEntry(2026, 1, 0.0, 0.1, 0.1), FlexEntry(2026, 2, 0.1, 0.2, 0.3), FlexEntry(2026, 3, 0.3, 0.7, 1.0)))
        assertEquals(1.0, r.quarters.single().flexChange)
    }
}
