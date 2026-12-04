package com.remotework.tracker

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Rounding like the desktop app (`services/timeexact.py`): a shown value is decided once on the exact ratio
 * (seconds / count), halves away from zero, never first to the second and then to two decimals, and never half to
 * even. All values are invented.
 */
class RoundingParityTest {
    private val tol = 1e-9
    private val today = LocalDate(2026, 11, 6)

    // ---- the helper ----

    @Test
    fun aRatioIsRoundedOnceToTwoDecimalsOfAnHour() {
        assertEquals(5.63, TimeExact.ratioHours(324570, 16), tol)            // 20285.625 s, not 20286 s = 5.635 h
        assertEquals(5.64, TimeExact.ratioHours(324576, 16), tol)            // 20286 s = 5.635 h: half away
        assertEquals(-5.64, TimeExact.ratioHours(-324576, 16), tol)
        assertEquals(-5.63, TimeExact.ratioHours(-324570, 16), tol)
        assertEquals(1.93, TimeExact.ratioHours(76621, 11), tol)             // 6965.545 s
        assertEquals(0.0, TimeExact.ratioHours(100, 0), tol)                 // no count: 0
    }

    @Test
    fun aRatioIsRoundedToOneDecimalHalfAway() {
        assertEquals(1.3, TimeExact.ratioRounded(36000, 28800, 1), tol)      // 1.25
        assertEquals(0.3, TimeExact.ratioRounded(7200, 28800, 1), tol)       // 0.25
        assertEquals(0.1, TimeExact.ratioRounded(1440, 28800, 1), tol)       // 0.05
        assertEquals(-0.1, TimeExact.ratioRounded(-1440, 28800, 1), tol)
        assertEquals(2.3, TimeExact.ratioRounded(48600 * 1, 21600, 1), tol)  // 2.25
        assertEquals(10.1, TimeExact.ratioHours(36180, 1, 1), tol)           // 10.05 h
        assertEquals(0.0, TimeExact.ratioRounded(5, 0, 1), tol)
    }

    // ---- proposals: flextime days, months to the limit ----

    private fun state(entries: Map<String, List<WorkEntry>> = emptyMap(), perDay: Double = 8.0) = TrackerState(
        aktuellerMonat = "Oktober", aktuellesJahr = 2026,
        currentMonthData = MonthData("Oktober", 2026, 40.0, 0.0, 0.0, 0.0, 0.0),
        currentQuartal = "Q4/2026", dailyRecords = entries, sollStundenProTag = perDay
    )

    private fun advice(balance: Double, changes: List<Double>? = null, analysis: MonthAnalysis? = null): Advice {
        val series = changes?.mapIndexed { i, c -> FlexEntry(2026, i + 1, null, c, if (i == changes.lastIndex) balance else 0.0) }
            ?: listOf(FlexEntry(2026, 1, null, null, balance))
        return Flextime.advice(state(), today, series, analysis)
    }

    private fun Advice.value(code: AdviceCode, key: String) = items.first { it.code == code }.values.getValue(key)

    @Test
    fun flextimeDaysAreRoundedHalfAwayFromZero() {
        assertEquals(1.3, advice(40.0).value(AdviceCode.FLEX_DAYS, "days"), tol)    // 10 h / 8 h = 1.25
        assertEquals(0.3, advice(32.0).value(AdviceCode.FLEX_DAYS, "days"), tol)    // 2 h / 8 h = 0.25
        assertEquals(0.1, advice(30.4).value(AdviceCode.FLEX_DAYS, "days"), tol)    // 0.4 h / 8 h = 0.05
    }

    @Test
    fun monthsToTheLimitAreRoundedHalfAwayFromZero() {
        val a = advice(26.5, changes = listOf(6.0))                                  // 13.5 h / 6 h = 2.25 months
        assertEquals(2.3, a.value(AdviceCode.TREND_UP, "months"), tol)
        assertEquals(6.0, a.value(AdviceCode.TREND_UP, "trend"), tol)
    }

    // ---- month analysis and daily surplus ----

    private fun entry(day: String, seconds: Long) =
        // 08:00-16:30 with 30 min break is 8 h: the stored hours differ, so they are the authority
        WorkEntry(day, day, "08:00", "16:30", 30.0, 0.0, TimeExact.hours(seconds))

    /** The first 16 working days of November 2025: 15 days of [usual] seconds and one of [last] seconds. */
    private fun november(usual: Long, last: Long): MonthAnalysis {
        val days = listOf(3, 4, 5, 6, 7, 10, 11, 12, 13, 14, 17, 18, 19, 20, 21, 24).map { "2025-11-" + it.toString().padStart(2, '0') }
        val entries = days.mapIndexed { i, d -> d to listOf(entry(d, if (i == days.lastIndex) last else usual)) }.toMap()
        return Flextime.analyzeMonth(state(entries), 2025, 11, today)
    }

    @Test
    fun theAverageIsRoundedOnceOnTheExactRatio() {
        // the month analysis takes each day at 0.01 h (statement resolution): 15 days of 5.62 h and one of 5.70 h
        // = 90.00 h / 16 = 5.625 h, half away from zero 5.63 (half to even would give 5.62)
        val t = november(562 * 36L, 570 * 36L).totals
        assertEquals(16, t.daysWorked)
        assertEquals(9000 * 36L, t.netSeconds)
        assertEquals(5.63, t.avgNet!!, tol)
    }

    @Test
    fun theDailySurplusIsRoundedOnceOnTheExactRatio() {
        // 16 days with 7.91 h above 8 h in total (days at 0.01 h): 0.494375 h a day, rounded once 0.49
        val a = advice(45.0, analysis = november(28800 + 49 * 36L, 28800 + 56 * 36L))
        assertEquals(0.49, a.value(AdviceCode.DAILY_SURPLUS, "avgOver"), tol)
        assertEquals(7.9, a.value(AdviceCode.DAILY_SURPLUS, "perMonth"), tol)
    }

    @Test
    fun theSurplusPerMonthIsTheExactTotalRoundedHalfAway() {
        // 16 days with 36180 s = 10.05 h above 8 h in total (days at 0.01 h: 15 x 0.63 h + 0.60 h)
        val a = advice(45.0, analysis = november(28800 + 63 * 36L, 28800 + 60 * 36L))
        assertEquals(0.63, a.value(AdviceCode.DAILY_SURPLUS, "avgOver"), tol)
        assertEquals(10.1, a.value(AdviceCode.DAILY_SURPLUS, "perMonth"), tol)
    }

    // ---- flextime monitor ----

    private fun monitorState(total: Double, key: String, month: Int, records: List<WorkEntry> = emptyList()) = TrackerState(
        aktuellerMonat = "März", aktuellesJahr = 2026,
        currentMonthData = MonthData("März", 2026, 40.0, 176.0, 70.4, 0.0, 0.0),
        currentQuartal = "Q1/2026",
        dailyRecords = records.groupBy { it.datum },
        sollStundenProTag = 8.0,
        gleitzeitSaldo = FlexBalance(total = total, year = 2026, month = month, keyDate = key)
    )

    @Test
    fun thePlanUsesTheWholeRoomUpToTheLimit() {
        // February statement, 22 open working days in March 2026 and 33.47 h of room (120492 s, 5476.9 s a day)
        val m = assertNotNull(FlexMonitor.compute(monitorState(6.53, "2026-02-28", 2), LocalDate(2026, 3, 2)))
        assertEquals(22, m.plan.days.size)
        assertEquals(33.47, m.plan.room, tol)
        assertEquals(40.0, m.plan.endBalance, tol)
        assertTrue(m.plan.reachable)
        for (d in m.plan.days) {
            assertEquals(9.52, d.maxNet, tol)
            assertEquals(1.52, d.delta, tol)
            assertEquals(FlexMonitor.latestEndSeconds(d.start, 34276), d.latestEnd)   // 34276.9 s net: whole minutes only
        }
    }

    @Test
    fun theNegativePerDayValueIsRoundedOnceOnTheExactRatio() {
        // -55.00 h, 16 March worked 6179 s: 11 open days, 76621 s missing to -40 h = 6965.545 s a day
        val m = assertNotNull(FlexMonitor.compute(
            monitorState(-55.0, "2026-03-13", 3, listOf(entry("2026-03-16", 6179))), LocalDate(2026, 3, 16)))
        val n = assertNotNull(m.negative)
        assertEquals(21.28, n.need, tol)
        assertEquals(1.93, n.perDay!!, tol)
    }
}
