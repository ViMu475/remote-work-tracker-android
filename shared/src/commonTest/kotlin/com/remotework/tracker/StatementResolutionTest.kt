package com.remotework.tracker

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Statement resolution (0.01 h = 36 s), same rules as the desktop app. All values are invented.
 *
 * A. The latest time to leave allows 18 s (half of 0.01 h) on the allowed net time, so a plan day shown as 9.00 h
 *    max net really allows 9 h and not 8 h 59 min (which would end before the 45 min break and leave 16 min early).
 * B. The flex-month analysis takes each day at statement resolution (the time system credits each day at two
 *    decimals), so the columns add up and a month that agrees day by day shows a difference of 0.00.
 */
class StatementResolutionTest {

    private fun state(entries: List<WorkEntry> = emptyList(), saldo: FlexBalance? = null, verlauf: List<FlexEntry> = emptyList()) = TrackerState(
        aktuellerMonat = "März", aktuellesJahr = 2029,
        currentMonthData = MonthData("März", 2029, 40.0, 168.0, 67.2, 0.0, 0.0),
        currentQuartal = "Q1/2029",
        dailyRecords = entries.groupBy { it.datum },
        sollStundenProTag = 8.0,
        gleitzeitSaldo = saldo,
        gleitzeitVerlauf = verlauf
    )

    private fun entry(datum: String, start: String, end: String, pause: Double = 0.0): WorkEntry {
        val net = TrackerCalculations.calculateNetHours(start, end, pause).netHours
        return WorkEntry("$datum|$start", datum, start, end, pause, net, net)
    }

    private fun minutes(clock: String): Int = clock.split(":").let { it[0].toInt() * 60 + it[1].toInt() }

    // ---- A. latest end ----

    @Test
    fun latestEndAllowsHalfAHundredthOfAnHour() {
        // 8.9981 h = 32393 s: 7 s short of 9 h, within 18 s -> 540 min net -> 08:00 + 9 h + 45 min break
        assertEquals("17:45", FlexMonitor.latestEndSeconds("08:00", 32393L))
        assertEquals("17:45", FlexMonitor.latestEndSeconds("08:00", 32382L))     // 18 s short: still 9 h
        // 19 s short of 9 h is beyond the tolerance: 539 min net, which ends before the 45 min break applies
        assertEquals("17:29", FlexMonitor.latestEndSeconds("08:00", 32381L))
        assertEquals("17:45", FlexMonitor.latestEndSeconds("08:00", 32400L))
        assertEquals("08:00", FlexMonitor.latestEndSeconds("08:00", 0L))
        assertEquals("08:00", FlexMonitor.latestEndSeconds("08:00", 41L))        // 41 + 18 s < 1 min
        assertEquals("08:01", FlexMonitor.latestEndSeconds("08:00", 42L))        // 42 + 18 s = 1 min
        assertEquals("17:45", FlexMonitor.latestEnd("08:00", 8.9981))
    }

    @Test
    fun planDayShownAsNineHoursLeavesAtQuarterToSix() {
        // 40 - 19.04 = 20.96 h over the 21 working days of September 2030 = 0.9981 h a day above the 8 h target
        val s = state(saldo = FlexBalance(total = 19.04, year = 2030, month = 8, keyDate = "2030-08-31"))
        val m = assertNotNull(FlexMonitor.compute(s, LocalDate(2030, 9, 2)))
        assertEquals(21, m.plan.days.size)
        for (d in m.plan.days) {
            assertEquals(9.0, d.maxNet, "max net ${d.datum}")
            assertEquals("08:00", d.start)
            assertEquals("17:45", d.latestEnd, "leave by ${d.datum}")
            // leaving at the latest end gives a net time within one minute of the shown max net
            val gross = minutes(d.latestEnd!!) - minutes(d.start)
            val net = gross - TrackerCalculations.statementBreakMinutes(gross)
            assertTrue(kotlin.math.abs(net - d.maxNet * 60) <= 1.0, "net $net min vs ${d.maxNet} h on ${d.datum}")
        }
    }

    @Test
    fun leavingAtTheLatestEndStaysWithinAMinuteOfMaxNetForManyBalances() {
        for (centi in 1800..2400 step 7) {
            val total = centi / 100.0
            val s = state(saldo = FlexBalance(total = total, year = 2030, month = 8, keyDate = "2030-08-31"))
            val m = assertNotNull(FlexMonitor.compute(s, LocalDate(2030, 9, 2)))
            val d = m.plan.days.first()
            val gross = minutes(d.latestEnd!!) - minutes(d.start)
            val net = gross - TrackerCalculations.statementBreakMinutes(gross)
            assertTrue(kotlin.math.abs(net - d.maxNet * 60) <= 1.0, "balance $total: net $net min vs ${d.maxNet} h")
        }
    }

    // ---- B. flex-month analysis at statement resolution ----

    private val threeDays = listOf("2029-03-05", "2029-03-06", "2029-03-07").map { entry(it, "08:00", "15:50") }   // 7 h 50 min each

    @Test
    fun monthAnalysisAddsUpTheDaysAtStatementResolution() {
        // March 2029: 21 working days (Good Friday 30 March) = 168 h target; the statement credits 7.83 h a day
        val s = state(threeDays, verlauf = listOf(FlexEntry(2029, 3, 0.0, -144.51, -144.51)))
        val a = Flextime.analyzeMonth(s, 2029, 3, LocalDate(2029, 4, 10))
        assertEquals(listOf(7.83, 7.83, 7.83), a.days.filter { it.entries > 0 }.map { it.net })
        assertEquals(23.49, a.weeks.first { it.days == 3 }.net)
        assertEquals(23.49, a.totals.net)
        assertEquals(23.49, a.totals.remote)
        assertEquals(168.0, a.totals.soll)
        assertEquals(-144.51, a.totals.deltaCalc)
        assertEquals(0.0, a.difference)
        assertEquals(3 * 783 * 36L, a.totals.netSeconds)
        assertEquals(7.83, a.totals.avgNet)
        assertEquals(-144.51, a.days.last().balance)
    }

    @Test
    fun averageIsTheMeanOfTheDayValuesRoundedOnce() {
        // 3 min = 0.05 h and 1 min = 0.0167 h -> 0.02 h: mean 0.035 -> 0.04 (exact seconds would give 0.03)
        val s = state(listOf(entry("2029-03-05", "08:00", "08:03"), entry("2029-03-06", "08:00", "08:01")))
        val t = Flextime.analyzeMonth(s, 2029, 3, LocalDate(2029, 4, 10)).totals
        assertEquals(0.07, t.net)
        assertEquals(0.04, t.avgNet)
        assertEquals(2, t.daysWorked)
    }

    @Test
    fun otherTotalsStayExact() {
        // the repository-independent monitor still counts the exact seconds of a day after the key date
        val s = state(listOf(entry("2029-03-05", "08:00", "15:50")),
            saldo = FlexBalance(total = 0.0, year = 2029, month = 3, keyDate = "2029-03-02"))
        val m = assertNotNull(FlexMonitor.compute(s, LocalDate(2029, 3, 6)))
        assertEquals(28200L - 8 * 3600L, m.currentSeconds)
    }
}
