package com.remotework.tracker

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * "Like SAP: 2 decimals" (release 1.3.1): every limit decision (over / exceeded / warning, traffic light, quota
 * adjustment) is made on the values at statement resolution, 0.01 h = 36 s rounded half away from zero, so what the
 * screen shows and how it is rated agree. Sums stay exact to the second. Same rule as the desktop app. Invented values.
 */
class LimitDecisionTest {
    private fun h(hours: Double, plusSeconds: Long = 0) = TimeExact.hours(TimeExact.seconds(hours) + plusSeconds)

    // ---- the helpers ----

    @Test
    fun aboveOnlyWhenTheTwoDecimalValueIsAbove() {
        val limit = TimeExact.seconds(40.0)
        assertFalse(TimeExact.centiAbove(limit, limit))
        assertFalse(TimeExact.centiAbove(limit + 12, limit))
        assertFalse(TimeExact.centiAbove(limit + 17, limit))
        assertTrue(TimeExact.centiAbove(limit + 18, limit))
        assertTrue(TimeExact.centiAbove(limit + 36, limit))
        assertFalse(TimeExact.centiAbove(40.0 + 12.0 / 3600, 40.0))
        assertTrue(TimeExact.centiAbove(40.0 + 18.0 / 3600, 40.0))
    }

    @Test
    fun belowOnlyWhenTheTwoDecimalValueIsBelow() {
        val limit = -TimeExact.seconds(40.0)
        assertFalse(TimeExact.centiBelow(limit, limit))
        assertFalse(TimeExact.centiBelow(limit - 12, limit))
        assertFalse(TimeExact.centiBelow(limit - 17, limit))
        assertTrue(TimeExact.centiBelow(limit - 18, limit))
        assertTrue(TimeExact.centiBelow(limit - 36, limit))
        assertFalse(TimeExact.centiBelow(-40.0 - 12.0 / 3600, -40.0))
        assertTrue(TimeExact.centiBelow(-40.0 - 18.0 / 3600, -40.0))
    }

    @Test
    fun aLimitBetweenTwoHundredthsIsTakenAsShown() {
        // 69.375 h limit shows 69.38: 69.375 h + 12 s shows 69.38 as well (not over), 69.39 is over
        assertFalse(TimeExact.centiAbove(h(69.375, 12), 69.375))
        assertFalse(TimeExact.centiAbove(h(69.375, 18), 69.375))
        assertFalse(TimeExact.centiAbove(69.38, 69.375))
        assertTrue(TimeExact.centiAbove(69.39, 69.375))
    }

    // ---- flextime traffic light ----

    @Test
    fun theTrafficLightIsDecidedOnTwoDecimals() {
        assertEquals(FlexStatus.YELLOW_POS, Flextime.status(40.0))
        assertEquals(FlexStatus.YELLOW_POS, Flextime.status(h(40.0, 12)))
        assertEquals(FlexStatus.YELLOW_POS, Flextime.status(h(40.0, 17)))
        assertEquals(FlexStatus.RED_POS, Flextime.status(h(40.0, 18)))
        assertEquals(FlexStatus.RED_POS, Flextime.status(h(40.0, 36)))
        assertEquals(FlexStatus.OK, Flextime.status(h(35.0, 17)))
        assertEquals(FlexStatus.YELLOW_POS, Flextime.status(h(35.0, 18)))
        assertEquals(FlexStatus.OK, Flextime.status(-40.0))
        assertEquals(FlexStatus.OK, Flextime.status(h(-40.0, -12)))
        assertEquals(FlexStatus.OK, Flextime.status(h(-40.0, -17)))
        assertEquals(FlexStatus.YELLOW_NEG, Flextime.status(h(-40.0, -18)))
        assertEquals(FlexStatus.YELLOW_NEG, Flextime.status(h(-60.0, -17)))
        assertEquals(FlexStatus.RED_NEG, Flextime.status(h(-60.0, -18)))
    }

    // ---- final report ----

    private fun month(name: String, remote: Double, max: Double) = MonthData(name, 2025, 40.0, 176.0, max, remote, 150.0, quartal = "Q4/2025")

    @Test
    fun aMonthIsOverItsQuotaOnlyWhenTheShownValueIsOver() {
        assertFalse(FinalReport.isOverQuota(month("Oktober", 70.4, 70.4)))
        assertFalse(FinalReport.isOverQuota(month("Oktober", h(70.4, 12), 70.4)))
        assertFalse(FinalReport.isOverQuota(month("Oktober", h(70.4, 17), 70.4)))
        assertTrue(FinalReport.isOverQuota(month("Oktober", h(70.4, 18), 70.4)))
        assertTrue(FinalReport.isOverQuota(month("Oktober", h(70.4, 36), 70.4)))
        assertFalse(FinalReport.isOverQuota(month("Oktober", h(69.375, 12), 69.375)))
        assertTrue(FinalReport.isOverQuota(month("Oktober", 69.39, 69.375)))
    }

    @Test
    fun theRatingIsDecidedOnTwoDecimals() {
        assertEquals(FinalReport.Rating.TIGHT, FinalReport.rate(70.4, 70.4))
        assertEquals(FinalReport.Rating.TIGHT, FinalReport.rate(h(70.4, 12), 70.4))
        assertEquals(FinalReport.Rating.TIGHT, FinalReport.rate(h(70.4, 17), 70.4))
        assertEquals(FinalReport.Rating.EXCEEDED, FinalReport.rate(h(70.4, 18), 70.4))
        assertEquals(FinalReport.Rating.EXCEEDED, FinalReport.rate(h(70.4, 36), 70.4))
        // tight from above 90 %: 90 % of 100 h = 90 h
        assertEquals(FinalReport.Rating.GOOD, FinalReport.rate(h(90.0, 17), 100.0))
        assertEquals(FinalReport.Rating.TIGHT, FinalReport.rate(h(90.0, 18), 100.0))
        // 90 % of the SHOWN limit (desktop parity): limit 360020 s shows 100.01 -> threshold 90.009;
        // remote 90.01 is above it (90 % of the exact limit would round to 90.01 and say GOOD)
        assertEquals(FinalReport.Rating.TIGHT, FinalReport.rate(324036 / 3600.0, 360020 / 3600.0))
    }

    @Test
    fun aQuarterSumsExactlyAndDecidesOnTwoDecimals() {
        // each month 12 s over its limit (shown equal, not over); the quarter is 36 s = 0.01 h over: exceeded
        val months = listOf(month("Oktober", h(70.4, 12), 70.4), month("November", h(64.0, 12), 64.0), month("Dezember", h(62.4, 12), 62.4))
        val q = FinalReport.build(months).quarters.single()
        assertEquals(0, q.monthsOver)
        assertEquals(FinalReport.Rating.EXCEEDED, q.rating)
        assertEquals(TimeExact.seconds(196.8) + 36, TimeExact.seconds(q.remote))
        // only 12 s over the quarter: not exceeded
        val atLimit = listOf(month("Oktober", h(70.4, 12), 70.4), month("November", 64.0, 64.0), month("Dezember", 62.4, 62.4))
        val q2 = FinalReport.build(atLimit).quarters.single()
        assertEquals(FinalReport.Rating.TIGHT, q2.rating)
        assertEquals(FinalReport.Rating.TIGHT, FinalReport.build(atLimit).overall.rating)
    }

    // ---- flextime monitor ----

    private val tuesday = LocalDate(2026, 3, 17)

    /** Statement balance [total] up to Friday 13 March, Monday 16 March worked 8 h + [plusSeconds] (target 8 h). */
    private fun flexState(total: Double, plusSeconds: Long) = TrackerState(
        aktuellerMonat = "März", aktuellesJahr = 2026,
        currentMonthData = MonthData("März", 2026, 40.0, 176.0, 70.4, 0.0, 0.0),
        currentQuartal = "Q1/2026",
        dailyRecords = mapOf("2026-03-16" to listOf(
            WorkEntry("m", "2026-03-16", "08:00", "16:30", (1800 - plusSeconds) / 60.0, 0.0, TimeExact.hours(8 * 3600 + plusSeconds))
        )),
        sollStundenProTag = 8.0,
        gleitzeitSaldo = FlexBalance(total = total, year = 2026, month = 3, keyDate = "2026-03-13")
    )

    private fun monitor(total: Double, plusSeconds: Long) = assertNotNull(FlexMonitor.compute(flexState(total, plusSeconds), tuesday))

    @Test
    fun theMonitorDecidesTheLimitOnTwoDecimals() {
        for (plus in listOf(0L, 12L, 17L)) {
            val m = monitor(40.0, plus)
            assertEquals(TimeExact.seconds(40.0) + plus, m.currentSeconds)
            assertEquals(40.0, m.current)
            assertFalse(m.mustInform, "+$plus s")
            assertEquals(FlexStatus.YELLOW_POS, m.status)
            assertEquals(0.0, m.overBy)
            assertNull(m.plan.flexDays, "+$plus s")
            assertTrue(m.plan.reachable)
        }
        for (plus in listOf(18L, 36L)) {
            val m = monitor(40.0, plus)
            assertEquals(40.01, m.current)
            assertTrue(m.mustInform, "+$plus s")
            assertEquals(FlexStatus.RED_POS, m.status)
            assertEquals(0.01, m.overBy)
            assertNotNull(m.plan.flexDays)
        }
    }

    @Test
    fun theCapIsDecidedOnTwoDecimals() {
        assertNull(monitor(60.0, 12).capInfo)
        assertNull(monitor(60.0, 17).capInfo)
        assertEquals(0.01, assertNotNull(monitor(60.0, 18).capInfo).overNow)
        assertEquals(0.01, assertNotNull(monitor(60.0, 36).capInfo).overNow)
    }

    @Test
    fun belowMinusFortyIsDecidedOnTwoDecimals() {
        assertNull(monitor(-40.0, 0).negative)
        assertNull(monitor(-40.0, -12).negative)
        assertNull(monitor(-40.0, -17).negative)
        assertEquals(FlexStatus.OK, monitor(-40.0, -17).status)
        val n = assertNotNull(monitor(-40.0, -18).negative)
        assertEquals(FlexStatus.YELLOW_NEG, n.status)
        assertEquals(0.01, n.need)
        assertNotNull(monitor(-40.0, -36).negative)
    }

    @Test
    fun theEntryPreviewIsAboveTheLimitOnlyWhenTheShownValueIsAbove() {
        // 40 h on Tuesday, Tuesday worked 8 h (its target) + x s
        val state = flexState(40.0, 0)
        val m = assertNotNull(FlexMonitor.compute(state, tuesday))
        fun preview(plusSeconds: Long) = assertNotNull(FlexMonitor.previewEntry(state, m, "2026-03-17", TimeExact.hours(8 * 3600 + plusSeconds)))
        assertFalse(FlexMonitor.isAboveLimit(preview(0)))
        assertFalse(FlexMonitor.isAboveLimit(preview(12)))
        assertFalse(FlexMonitor.needsConfirmation(preview(12)))
        assertFalse(FlexMonitor.isAboveLimit(preview(17)))
        assertTrue(FlexMonitor.isAboveLimit(preview(18)))
        assertTrue(FlexMonitor.needsConfirmation(preview(18)))
        assertTrue(FlexMonitor.isAboveLimit(preview(36)))
    }

    @Test
    fun thePreviousMonthAtTheLimitPlusTwelveSecondsIsNotOver() {
        val state = flexState(30.0, 0).copy(gleitzeitVerlauf = listOf(FlexEntry(2026, 2, null, null, h(40.0, 12))))
        assertNull(assertNotNull(FlexMonitor.compute(state, tuesday)).previousOver)
        val over = flexState(30.0, 0).copy(gleitzeitVerlauf = listOf(FlexEntry(2026, 2, null, null, 40.01)))
        assertNotNull(assertNotNull(FlexMonitor.compute(over, tuesday)).previousOver)
    }
}
