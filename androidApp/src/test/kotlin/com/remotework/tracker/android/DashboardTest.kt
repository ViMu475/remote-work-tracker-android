package com.remotework.tracker.android

import com.remotework.tracker.CheckFinding
import com.remotework.tracker.CheckLevel
import com.remotework.tracker.FlexEntry
import com.remotework.tracker.FlexStatus
import com.remotework.tracker.MonthData
import com.remotework.tracker.WorkEntry
import com.remotework.tracker.WorkLocations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Pure helpers of the dashboard (design direction 2): sparkline, ring, week strip, dot colours, month switcher. */
class DashboardTest {

    private fun entry(date: String, location: String?, remote: Double = 8.0, total: Double = 8.0) =
        WorkEntry("id_$date$location", date, "08:00", "16:30", 30.0, remote, total, location = location)

    private fun finding(date: String, level: CheckLevel, code: String = "C") = CheckFinding(date, level, code, "de $code", "en $code")

    // ---- sparkline ----

    @Test
    fun sparklineNormalisesToTheUnitSquareWithTheHighestValueAtTheTop() {
        val p = sparklinePoints(listOf(10.0, 20.0, 15.0))
        assertEquals(3, p.size)
        assertEquals(0f, p[0].x, 1e-6f)
        assertEquals(0.5f, p[1].x, 1e-6f)
        assertEquals(1f, p[2].x, 1e-6f)
        assertEquals(1f, p[0].y, 1e-6f)      // lowest value at the bottom
        assertEquals(0f, p[1].y, 1e-6f)      // highest value at the top
        assertEquals(0.5f, p[2].y, 1e-6f)
    }

    @Test
    fun sparklineHandlesFlatSingleEmptyAndNonFiniteValues() {
        assertTrue(sparklinePoints(emptyList()).isEmpty())
        assertEquals(listOf(SparkPoint(1f, 0.5f)), sparklinePoints(listOf(7.0)))
        assertTrue(sparklinePoints(listOf(3.0, 3.0, 3.0)).all { it.y == 0.5f })
        assertEquals(2, sparklinePoints(listOf(1.0, Double.NaN, 2.0)).size)
    }

    @Test
    fun trendValuesUseTheMonthEndBalancesAndTodayAndKeepTheLastTwelve() {
        val series = listOf(FlexEntry(2030, 9, gesamt = 10.0), FlexEntry(2030, 10, aktuell = 2.0), FlexEntry(2030, 11, gesamt = 12.5))
        assertEquals(listOf(10.0, 12.5, 14.0), flexTrendValues(series, 14.0))
        assertEquals(listOf(10.0, 12.5), flexTrendValues(series, null))
        val long = (1..20).map { FlexEntry(2030, 1, gesamt = it.toDouble()) }
        assertEquals((10..20).map { it.toDouble() } + 99.0, flexTrendValues(long, 99.0))
    }

    // ---- ring ----

    @Test
    fun ringFractionIsClampedToAFullRing() {
        assertEquals(0.38f, ringFraction(38.0), 1e-6f)
        assertEquals(0f, ringFraction(0.0), 0f)
        assertEquals(0f, ringFraction(-5.0), 0f)
        assertEquals(0f, ringFraction(Double.NaN), 0f)
        assertEquals(1f, ringFraction(140.0), 0f)
    }

    @Test
    fun theQuotaLightFollowsTheRemoteHoursLeft() {
        fun data(max: Double, ist: Double) = MonthData("November", 2030, 45.0, 160.0, max, ist, 120.0)
        assertEquals(RemainingLevel.OK, quotaLevel(data(72.0, 40.0)))
        assertEquals(RemainingLevel.LOW, quotaLevel(data(72.0, 65.0)))
        assertEquals(RemainingLevel.OVER_QUOTA, quotaLevel(data(72.0, 73.0)))
        assertEquals("Gelb · knapp", quotaLightText(RemainingLevel.LOW, "de"))
        assertEquals("Red · exceeded", quotaLightText(RemainingLevel.OVER_QUOTA, "en"))
    }

    @Test
    fun theRingIsDescribedWithTheConfiguredQuotaNotAFixedForty() {
        val d = MonthData("November", 2030, 55.0, 160.0, 88.0, 60.0, 120.0, tatsaechlicheRemoteQuote = 37.5)
        assertEquals("Remote-Quote 37,5 % von höchstens 55 %, noch 28 h frei, Grün · im Rahmen", ringDescription(d, "de"))
        assertEquals("Remote quota 37.5 % of at most 55 %, 28 h left, Green · on track", ringDescription(d, "en"))
    }

    // ---- week strip ----

    @Test
    fun aDayDotShowsTheOpenFindingFirstThenTheLocation() {
        val red = finding("2030-11-19", CheckLevel.RED, "R")
        val yellow = finding("2030-11-19", CheckLevel.YELLOW, "Y")
        assertEquals(DayDot.RED, dayDot(emptyList(), listOf(yellow, red), emptySet(), future = false))
        assertEquals(DayDot.YELLOW, dayDot(emptyList(), listOf(yellow, red), setOf(red.key), future = false))
        assertEquals(DayDot.EMPTY, dayDot(emptyList(), listOf(yellow, red), setOf(red.key, yellow.key), future = false))
        assertEquals(DayDot.FUTURE, dayDot(emptyList(), emptyList(), emptySet(), future = true))
        assertEquals(DayDot.REMOTE, dayDot(listOf(entry("d", WorkLocations.REMOTE)), emptyList(), emptySet(), false))
        assertEquals(DayDot.OFFICE, dayDot(listOf(entry("d", WorkLocations.OFFICE, remote = 0.0)), emptyList(), emptySet(), false))
        assertEquals(DayDot.MIXED, dayDot(listOf(entry("d", WorkLocations.MIXED, remote = 3.0)), emptyList(), emptySet(), false))
        assertEquals(
            DayDot.MIXED,
            dayDot(listOf(entry("a", WorkLocations.REMOTE), entry("b", WorkLocations.OFFICE, remote = 0.0)), emptyList(), emptySet(), false)
        )
        // older entries without a stored location: derived from the hours
        assertEquals(DayDot.OFFICE, dayDot(listOf(entry("d", null, remote = 0.0)), emptyList(), emptySet(), false))
    }

    @Test
    fun theStripListsTheWorkingDaysOfTheMonthAndFlaggedOrWorkedWeekendDays() {
        val today = LocalDate.of(2030, 11, 25)
        val entries = listOf(entry("2030-11-25", WorkLocations.REMOTE), entry("2030-11-23", WorkLocations.OFFICE, remote = 0.0))
        val findings = listOf(finding("2030-11-19", CheckLevel.RED), finding("2030-11-21", CheckLevel.YELLOW))
        val days = weekStripDays(2030, 11, today, entries, findings, emptySet(), "de")
        // November 2030: 21 weekdays, 1 November (All Saints' Day) is a holiday in Bavaria, plus Saturday the 23rd
        assertEquals(21, days.size)
        assertFalse(days.any { it.date == "2030-11-01" })
        assertFalse(days.any { it.date == "2030-11-24" })                // Sunday without anything
        val byDate = days.associateBy { it.date }
        assertEquals(DayDot.OFFICE, byDate.getValue("2030-11-23").dot)
        assertEquals(DayDot.RED, byDate.getValue("2030-11-19").dot)
        assertEquals(DayDot.YELLOW, byDate.getValue("2030-11-21").dot)
        assertEquals(DayDot.EMPTY, byDate.getValue("2030-11-20").dot)
        assertEquals(DayDot.FUTURE, byDate.getValue("2030-11-26").dot)
        val todayChip = byDate.getValue("2030-11-25")
        assertTrue(todayChip.isToday && todayChip.hasEntry)
        assertEquals(DayDot.REMOTE, todayChip.dot)
        assertEquals("Mo", todayChip.weekday)
        assertEquals("Mon", weekStripDays(2030, 11, today, entries, findings, emptySet(), "en").first { it.isToday }.weekday)
        assertEquals(days.map { it.date }.sorted(), days.map { it.date })
    }

    @Test
    fun theStripStartsSoThatTodayIsTheSixthChip() {
        val today = LocalDate.of(2030, 11, 25)
        val days = weekStripDays(2030, 11, today, emptyList(), emptyList(), emptySet(), "de")
        val start = stripStartIndex(days, today)
        assertEquals("2030-11-25", days[start + 5].date)
        assertEquals(0, stripStartIndex(days, LocalDate.of(2030, 11, 4)))        // early in the month
        assertEquals(0, stripStartIndex(days, LocalDate.of(2030, 10, 1)))        // a month in the future
        assertEquals(days.size - 6, stripStartIndex(days, LocalDate.of(2031, 1, 1)))   // a past month: its end
    }

    @Test
    fun chipDescriptionNamesDayStateAndToday() {
        val day = StripDay("2030-11-19", 19, "Di", DayDot.RED, isToday = false, hasEntry = false)
        assertEquals("Di 19.11.: unvollständig", chipDescription(day, "de"))
        assertEquals("Mon 11-25: Remote, today", chipDescription(StripDay("2030-11-25", 25, "Mon", DayDot.REMOTE, true, true), "en"))
    }

    // ---- colours ----

    @Test
    fun dotColoursUseTheNewTokens() {
        for (p in listOf(DesignTokens.light, DesignTokens.dark)) {
            assertEquals(p.remoteDot, dotColor(DayDot.REMOTE, p))
            assertEquals(p.remoteDot, dotColor(DayDot.MIXED, p))
            assertEquals(p.officeDot, dotColor(DayDot.OFFICE, p))
            assertEquals(p.error, dotColor(DayDot.RED, p))
            assertEquals(p.warning, dotColor(DayDot.YELLOW, p))
            assertEquals(p.outline, dotColor(DayDot.FUTURE, p))
        }
        assertEquals(0xFF4F46E5, DesignTokens.light.remoteDot)
        assertEquals(0xFF64748B, DesignTokens.light.officeDot)
        assertEquals(0xFFFEF2F2, DesignTokens.light.errRow)
        assertEquals(0xFFFFFBEB, DesignTokens.light.warnRow)
        assertEquals(0xFFA5B4FC, DesignTokens.dark.remoteDot)
        assertEquals(0xFF94A3B8, DesignTokens.dark.officeDot)
        assertEquals(0xFF2E1A1E, DesignTokens.dark.errRow)
        assertEquals(0xFF2A2614, DesignTokens.dark.warnRow)
    }

    @Test
    fun chipColoursHighlightTodayAndFlaggedDaysWithReadableText() {
        for (p in listOf(DesignTokens.light, DesignTokens.dark)) {
            assertEquals(p.primary to p.onPrimary, chipColors(DayDot.RED, isToday = true, p = p))
            assertEquals(p.errorContainer to p.onErrorContainer, chipColors(DayDot.RED, false, p))
            assertEquals(p.warningContainer to p.onWarningContainer, chipColors(DayDot.YELLOW, false, p))
            for (dot in DayDot.values()) for (today in listOf(true, false)) {
                val (bg, fg) = chipColors(dot, today, p)
                assertTrue("$dot/$today text", DesignTokens.contrast(fg, bg) >= 4.5)
                if (!today) assertTrue("$dot dot", DesignTokens.contrast(dotColor(dot, p), bg) >= 3.0)
            }
        }
    }

    // ---- texts ----

    @Test
    fun lightTextsAndSignedNumbers() {
        assertEquals("Grün · im Rahmen", flexLightText(FlexStatus.OK, "de"))
        assertEquals("Rot · über der Grenze", flexLightText(FlexStatus.RED_POS, "de"))
        assertEquals("Yellow · in deficit", flexLightText(FlexStatus.YELLOW_NEG, "en"))
        assertEquals("", flexLightText(null, "de"))
        assertEquals("+12,5", signedShort(12.5, "de"))
        assertEquals("-3.25", signedShort(-3.25, "en"))
        assertEquals("0", signedShort(0.0, "de"))
        assertEquals(
            "Gleitzeit-Verlauf mit 3 Werten: Tiefstand -2 h, Höchststand +12,5 h, heute +4 h",
            sparkDescription(listOf(-2.0, 12.5, 4.0), "de")
        )
        assertEquals("", sparkDescription(emptyList(), "de"))
    }

    // ---- month switcher ----

    @Test
    fun monthSwitcherStepsOverTheYearAndStaysWithinTheData() {
        assertEquals(2030 to 12, shiftMonth(2031, 1, -1))
        assertEquals(2031 to 1, shiftMonth(2030, 12, 1))
        val today = LocalDate.of(2030, 11, 25)
        val (first, last) = monthBounds(listOf(2030 to 9, 2030 to 10), today, 2030 to 10)
        assertEquals(2030 to 9, first)
        assertEquals(2030 to 11, last)
        assertTrue(monthLess(first, 2030 to 10))
        assertFalse(monthLess(2030 to 11, last))
        assertTrue(monthLess(2029 to 12, 2030 to 1))
    }
}
