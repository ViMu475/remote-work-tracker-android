package com.remotework.tracker

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.math.abs
import kotlin.math.floor
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Deep mathematical, property-based, and cross-platform parity tests (Levels B–H).
 * Mirrors desktop `tests/test_deep_math.py` so both platforms prove the exact same invariants.
 */
class DeepMathTest {

    private fun oracleCenti(seconds: Long): Long {
        val a = abs(seconds)
        val c = (a * 100L + 1800L) / 3600L
        return if (seconds < 0) -c else c
    }

    // ── Level B: Exhaustive Rounding, Symmetry & Bijection Proofs ────────────────────────────

    @Test
    fun all36RemaindersSymmetryAndMonotonicity() {
        var prev: Long? = null
        for (s in -720L..720L) {
            val c = TimeExact.centiHours(s)
            assertEquals(oracleCenti(s), c, "centi mismatch at s=$s")
            assertEquals(-c, TimeExact.centiHours(-s), "centi asymmetry at s=$s")
            assertEquals(-TimeExact.round2(s), TimeExact.round2(-s), 1e-12, "round2 asymmetry at s=$s")
            if (prev != null) assertTrue(c >= prev, "non-monotonic at s=$s")
            prev = c
        }
    }

    @Test
    fun hoursAndMinutesFloatRoundtripBijection() {
        for (s in -360000L..360000L) {
            assertEquals(s, TimeExact.seconds(TimeExact.hours(s)), "hours roundtrip drift at s=$s")
        }
        for (s in listOf(-3600000L, -3599999L, -86401L, 86401L, 3599999L, 3600000L)) {
            assertEquals(s, TimeExact.seconds(TimeExact.hours(s)))
        }
        for (s in 0L..86400L) {
            assertEquals(s, TimeExact.minuteSeconds(s.toDouble() / 60.0), "minutes roundtrip drift at s=$s")
        }
    }

    @Test
    fun statementHoursSingleRoundingNoDoubleRoundingOrBankersLeak() {
        val cases = listOf(
            0.0049 to 0L,
            0.005 to 1L,
            -0.0049 to 0L,
            -0.005 to -1L,
            1.005 to 101L,
            1.155 to 116L,
            2.675 to 268L,
            10.125 to 1013L,
            -10.125 to -1013L,
            35.005 to 3501L,
            40.005 to 4001L,
            -40.005 to -4001L,
            59.995 to 6000L,
        )
        for ((value, expectedCenti) in cases) {
            assertEquals(expectedCenti * 36L, TimeExact.statementSeconds(value), "statementSeconds($value)")
            val cleaned = Flextime.cleanEntry(FlexEntry(2026, 3, gesamt = value))
            assertNotNull(cleaned)
            assertEquals(expectedCenti / 100.0, cleaned.gesamt!!, 1e-12, "Flextime.cleanEntry($value)")
        }
    }

    @Test
    fun singleRoundingRatioAcrossDenominators() {
        for (den in 2L..31L) {
            val numBelow = (100L * 36L + 18L) * den - 1L
            assertEquals(1.00, TimeExact.ratioHours(numBelow, den), 1e-12, "below half den=$den")
            val numHalf = (100L * 36L + 18L) * den
            assertEquals(1.01, TimeExact.ratioHours(numHalf, den), 1e-12, "exact half den=$den")
            assertEquals(-1.01, TimeExact.ratioHours(-numHalf, den), 1e-12, "neg half den=$den")
        }
    }

    @Test
    fun dec31HalfDayRoundsHalfAwayOnOddSeconds() {
        val perDayOdd = TimeExact.hours(28801L)
        val decSec = TrackerCalculations.sollSecondsMonth(2026, 12, perDayOdd)
        val fullDays = (TrackerCalculations.sollSecondsMonth(2026, 12, 8.0) - 14400L) / 28800L
        assertEquals(fullDays * 28801L + 14401L, decSec)
    }

    // ── Level C: Conservation Laws & Algebraic Invariants ────────────────────────────────────

    @Test
    fun foldMonth24MonthZeroDriftConservation() {
        val rng = Random(20261206)
        var records = HashMap<String, List<WorkEntry>>()
        var free = HashMap<String, String>()
        var state = TrackerState(
            aktuellerMonat = "Januar",
            aktuellesJahr = 2026,
            currentMonthData = MonthData("Januar", 2026, 40.0, 160.0, 64.0, 0.0, 0.0),
            currentQuartal = "Q1/2026",
            sollStundenProTag = 8.0,
            gleitzeitSaldo = FlexBalance(total = 12.34, year = 2025, month = 12, keyDate = "2025-12-31"),
        )
        var year = 2026
        var month = 1
        repeat(24) {
            val first = LocalDate(year, month, 1)
            val nextM = first.plus(1, DateTimeUnit.MONTH)
            var day = first
            while (day < nextM) {
                val iso = day.toString()
                if (day.dayOfWeek != DayOfWeek.SATURDAY && day.dayOfWeek != DayOfWeek.SUNDAY &&
                    !BavarianHolidays.isHoliday(iso) && !(day.monthNumber == 12 && day.dayOfMonth == 24)
                ) {
                    val roll = rng.nextDouble()
                    if (roll < 0.7) {
                        val dur = rng.nextLong(25000L, 37501L)
                        val startS = 8L * 3600L + rng.nextLong(0L, 1801L)
                        val endS = startS + dur + 1800L
                        records[iso] = listOf(
                            WorkEntry(
                                id = "$iso|1", datum = iso,
                                startTime = IndustrialTime.clockText(startS),
                                endTime = IndustrialTime.clockText(endS),
                                pauseMinutes = 30.0,
                                remoteStundenHeute = TimeExact.hours(dur),
                                totalStundenHeute = TimeExact.hours(dur),
                                location = WorkLocations.REMOTE,
                            )
                        )
                    } else if (roll < 0.85) {
                        free[iso] = FlexMonitor.FLEX_DAY
                    } else {
                        free[iso] = FlexMonitor.LEAVE
                    }
                }
                day = day.plus(1, DateTimeUnit.DAY)
            }
            state = state.copy(dailyRecords = records.toMap(), flexFreeDays = free.toMap())
            val afterMonth = nextM.plus(1, DateTimeUnit.DAY)
            val before = assertNotNull(FlexMonitor.compute(state, afterMonth)).currentSeconds!!
            val folded = FlexMonitor.foldMonth(state, year, month).first
            val prefix = "$year-${month.toString().padStart(2, '0')}-"
            val trimmed = folded.copy(dailyRecords = folded.dailyRecords.filterKeys { !it.startsWith(prefix) })
            val after = assertNotNull(FlexMonitor.compute(trimmed, afterMonth)).currentSeconds!!
            assertEquals(before, after, "drift in $year-$month")
            records = HashMap(trimmed.dailyRecords)
            free = HashMap(trimmed.flexFreeDays)
            state = trimmed
            year = nextM.year
            month = nextM.monthNumber
        }
    }

    @Test
    fun mixedEntry18sSnapVs19sPreservedCliff() {
        val snap = WorkEntry(
            id = "m1", datum = "2026-03-10", startTime = "08:00:00", endTime = "16:30:00",
            pauseMinutes = 30.0,
            remoteStundenHeute = TimeExact.hours(28782L),
            totalStundenHeute = TimeExact.hours(28800L),
            location = WorkLocations.MIXED,
        )
        assertEquals(28800L, TimeExact.entryNetSeconds(snap))
        assertEquals(28800L, TimeExact.entryRemoteSeconds(snap))

        val keep = snap.copy(remoteStundenHeute = TimeExact.hours(28781L))
        assertEquals(28781L, TimeExact.entryRemoteSeconds(keep))

        val legacy = WorkEntry(
            id = "l1", datum = "2026-03-10", startTime = "08:00", endTime = "16:20",
            pauseMinutes = 30.0, remoteStundenHeute = 7.83, totalStundenHeute = 7.83, location = null,
        )
        assertEquals(28200L, TimeExact.entryNetSeconds(legacy))
        assertEquals(28200L, TimeExact.entryRemoteSeconds(legacy))
    }

    @Test
    fun izSplitConservationForAllValidRemoteOfficePairs() {
        for (net in listOf(36L, 100L, 1800L, 28790L, 28800L, 29725L)) {
            for (rem in listOf(1L, 17L, 18L, net / 2, net - 19L).filter { it in 1..(net - 19L) }) {
                val e = WorkEntry(
                    id = "1", datum = "2026-03-10", startTime = "08:00:00",
                    endTime = IndustrialTime.clockText(8L * 3600L + net),
                    pauseMinutes = 0.0,
                    remoteStundenHeute = TimeExact.hours(rem),
                    totalStundenHeute = TimeExact.hours(net),
                    location = WorkLocations.MIXED,
                )
                val iz = IndustrialTime.entryIz(e, listOf(e))
                assertTrue(iz.mixed, "should be mixed for net=$net rem=$rem")
                assertEquals(iz.centi, iz.remoteCenti!! + iz.officeCenti!!, "R + B == dayCenti")
                assertTrue(iz.remoteCenti!! >= 0 && iz.officeCenti!! >= 0)
            }
        }
    }

    @Test
    fun permutationInvarianceInFinalReport() {
        val rng = Random(42)
        val history = listOf(
            MonthData("Januar", 2026, 40.0, 160.0, 64.0, TimeExact.hours(230417L), 160.0, quartal = "Q1/2026"),
            MonthData("Februar", 2026, 40.0, 160.0, 64.0, TimeExact.hours(230417L), 160.0, quartal = "Q1/2026"),
            MonthData("März", 2026, 40.0, 176.0, 70.4, TimeExact.hours(253400L), 176.0, quartal = "Q1/2026"),
        )
        val baseline = FinalReport.build(history)
        repeat(10) {
            assertEquals(baseline, FinalReport.build(history.shuffled(rng)))
        }
    }

    // ── Level D: Statutory Break Monotonicity & latestEnd Optimality ─────────────────────────

    @Test
    fun statementBreakMonotonicityAndBounds() {
        for (gap in listOf(0, 5, 15, 30, 44, 45, 60, 120)) {
            for (longest in listOf(0, 300, 360, 361, 500)) {
                var prevNet = -1
                for (work in 0..960) {
                    val lb = minOf(longest, work)
                    val b = TrackerCalculations.statementBreakMinutes(work, gap, lb)
                    assertTrue(b in 0..45)
                    val net = work - b
                    assertTrue(net >= prevNet, "net decreased at work=$work gap=$gap longest=$longest")
                    prevNet = net
                    if (gap > 0) assertTrue(b <= TrackerCalculations.statementBreakMinutes(work, gap - 1, lb))
                    if (work > 360 && lb <= 360) assertTrue(net >= 360)
                    if (work > 570 && lb <= 360 && gap == 0) assertTrue(net >= 540)
                }
            }
        }
    }

    @Test
    fun assignStatementBreaksNestedSpansGap() {
        val breaks = TrackerCalculations.assignStatementBreaks(
            listOf("08:00" to "14:00", "09:00" to "10:00", "14:15" to "16:15")
        )
        assertEquals(15.0, breaks.sum(), 1e-9)
        assertEquals(listOf(15.0, 0.0, 0.0), breaks)
    }

    @Test
    fun latestEndOptimalityAndClockTextWrapping() {
        assertEquals("00:00", IndustrialTime.clockText(86400L))
        assertEquals("23:59", IndustrialTime.clockText(-60L))
        for (start in listOf("07:30", "08:00", "08:06:17")) {
            val startS = TimeExact.clockSeconds(start)!!
            for (netSec in listOf(0L, 3600L, 6L * 3600L, 6L * 3600L + 18L, 8L * 3600L, 9L * 3600L, 9L * 3600L + 59L, 10L * 3600L)) {
                val endTxt = assertNotNull(FlexMonitor.latestEndSeconds(start, netSec))
                if (endTxt == "20:00") continue
                val endS = TimeExact.clockSeconds(endTxt)!!
                val grossMin = ((endS - startS) / 60L).toInt()
                val limitMin = floor((netSec + 18L) / 60.0).toInt()
                assertTrue(grossMin - TrackerCalculations.statementBreakMinutes(grossMin) <= limitMin)
                if (endS + 60L <= 20L * 3600L) {
                    assertTrue((grossMin + 1) - TrackerCalculations.statementBreakMinutes(grossMin + 1) > limitMin)
                }
            }
        }
    }

    // ── Level E: Flextime Monitor & Plan Solver Proofs ───────────────────────────────────────

    private fun monitorState(total: Double, key: String, month: Int, year: Int = 2026, records: List<WorkEntry> = emptyList()) =
        TrackerState(
            aktuellerMonat = MonthNames.getMonthName(month),
            aktuellesJahr = year,
            currentMonthData = MonthData(MonthNames.getMonthName(month), year, 40.0, 160.0, 64.0, 0.0, 0.0),
            currentQuartal = TrackerCalculations.getQuartalForMonth(MonthNames.getMonthName(month), year),
            dailyRecords = records.groupBy { it.datum },
            sollStundenProTag = 8.0,
            gleitzeitSaldo = FlexBalance(total = total, year = year, month = month, keyDate = key),
        )

    @Test
    fun dec31HalfDayFlexDaysReachability() {
        val m1 = assertNotNull(FlexMonitor.compute(monitorState(45.0, "2026-12-30", 12), LocalDate(2026, 12, 31)))
        assertFalse(m1.plan.flexDays!!.possible)

        val m2 = assertNotNull(FlexMonitor.compute(monitorState(43.0, "2026-12-30", 12), LocalDate(2026, 12, 31)))
        assertEquals(FlexDaysAlternative(3.0, 1, true, 39.0), m2.plan.flexDays)

        val m3 = assertNotNull(FlexMonitor.compute(monitorState(50.0, "2026-12-29", 12), LocalDate(2026, 12, 30)))
        assertEquals(FlexDaysAlternative(10.0, 2, true, 38.0), m3.plan.flexDays)
    }

    @Test
    fun negativeReachableAtStatementResolution() {
        val e12 = WorkEntry("1", "2026-03-30", "08:00:12", "16:30:00", 30.0, 0.0, TimeExact.hours(28800L - 12L))
        val m1 = assertNotNull(FlexMonitor.compute(monitorState(-42.0, "2026-03-29", 3, records = listOf(e12)), LocalDate(2026, 3, 31)))
        assertTrue(m1.negative!!.reachable)

        val e18 = WorkEntry("1", "2026-03-30", "08:00:18", "16:30:00", 30.0, 0.0, TimeExact.hours(28800L - 18L))
        val m2 = assertNotNull(FlexMonitor.compute(monitorState(-42.0, "2026-03-29", 3, records = listOf(e18)), LocalDate(2026, 3, 31)))
        assertFalse(m2.negative!!.reachable)
    }

    @Test
    fun previewEntryExactnessTheorem() {
        val base = monitorState(38.0, "2026-03-10", 3, records = listOf(
            WorkEntry("e1", "2026-03-11", "08:00", "16:30", 30.0, 0.0, 8.0)
        ))
        val m = assertNotNull(FlexMonitor.compute(base, LocalDate(2026, 3, 12)))
        for (netSec in listOf(28800L, 36000L, 38000L, 28817L, 28818L)) {
            val preview = assertNotNull(FlexMonitor.previewEntry(base, m, "2026-03-12", TimeExact.hours(netSec)))
            val afterEntry = WorkEntry(
                "new", "2026-03-12", "08:00:00",
                IndustrialTime.clockText(8L * 3600L + netSec + 1800L),
                30.0, 0.0, TimeExact.hours(netSec)
            )
            val updated = base.copy(dailyRecords = base.dailyRecords + ("2026-03-12" to listOf(afterEntry)))
            val actual = assertNotNull(FlexMonitor.compute(updated, LocalDate(2026, 3, 12)))
            assertEquals(actual.currentSeconds, preview.afterSeconds, "preview mismatch for netSec=$netSec")
        }
    }

    // ── Level F: Quota & Final Report Cross-Consistency ──────────────────────────────────────

    @Test
    fun tightFrom90PercentExactAcrossLimits() {
        for (l in 1..5000 step 7) {
            val limitH = l / 100.0
            val boundary = (9 * l) / 10
            for (r in listOf(maxOf(0, boundary - 1), boundary, boundary + 1, l, l + 1)) {
                val expected = when {
                    r > l -> FinalReport.Rating.EXCEEDED
                    10 * r > 9 * l -> FinalReport.Rating.TIGHT
                    else -> FinalReport.Rating.GOOD
                }
                assertEquals(expected, FinalReport.rate(r / 100.0, limitH), "r=$r l=$l")
            }
        }
    }

    @Test
    fun finalReportQuarterFlexChangeUsesStatementResolution() {
        val hist = listOf(
            MonthData("Januar", 2026, 40.0, 160.0, 64.0, 57.6, 160.0, quartal = "Q1/2026"),
            MonthData("Februar", 2026, 40.0, 160.0, 64.0, 57.61, 160.0, quartal = "Q1/2026"),
            MonthData("März", 2026, 40.0, 176.0, 70.4, 63.36, 176.0, quartal = "Q1/2026"),
        )
        val flex = listOf(
            FlexEntry(2026, 1, aktuell = 1.004, gesamt = 10.125),
            FlexEntry(2026, 2, aktuell = 1.004, gesamt = 11.13),
            FlexEntry(2026, 3, aktuell = 1.004, gesamt = 12.13),
        )
        val rep = FinalReport.build(hist, flex)
        assertEquals(3.0, rep.quarters[0].flexChange!!, 1e-12)
        assertEquals(FinalReport.Rating.TIGHT, rep.quarters[0].rating)
    }

    // ── Level G & H: Calendar & Strict Parser Matrix ─────────────────────────────────────────

    @Test
    fun leapYear2028AndIsoWeekRollover() {
        assertEquals(21L * 8L * 3600L, TrackerCalculations.sollSecondsMonth(2028, 2, 8.0))
        val st = TrackerState(
            aktuellerMonat = "Dezember", aktuellesJahr = 2025,
            currentMonthData = MonthData("Dezember", 2025, 40.0, 160.0, 64.0, 0.0, 0.0),
            currentQuartal = "Q4/2025",
            dailyRecords = mapOf("2025-12-29" to listOf(WorkEntry("1", "2025-12-29", "08:00", "16:30", 30.0, 8.0, 8.0))),
        )
        val res = Flextime.analyzeMonth(st, 2025, 12, LocalDate(2025, 12, 31))
        assertTrue(res.weeks.any { it.year == 2026 && it.week == 1 })
    }

    @Test
    fun strictParserMatrixMatchesDesktop() {
        val breakMatrix = listOf(
            "0" to 0L, "30" to 1800L, "45,5" to 2730L, "45.5" to 2730L, "0,5" to 30L, ".5" to 30L, ",5" to 30L,
            "45:30" to 2730L, "29:59" to 1799L, "1:00:30" to 3630L, "999:59" to 59999L,
            "+30" to null, "-5" to null, "5." to null, "1e2" to null,
            "1_000" to null, "45:60" to null, "٤٥" to null, "" to null, "abc" to null,
        )
        for ((text, expectedSec) in breakMatrix) {
            val parsed = IndustrialTime.parsePauseMinutes(text)
            if (expectedSec == null) assertNull(parsed, "break '$text' should be rejected")
            else assertEquals(expectedSec, TimeExact.minuteSeconds(assertNotNull(parsed, "break '$text'")))
        }

        val hoursMatrix = listOf(
            "0" to 0L, "4" to 14400L, "4,25" to 15300L, "4.25" to 15300L, "0,5" to 1800L, ".5" to 1800L, ",5" to 1800L,
            "4:15" to 15300L, "4:15:18" to 15318L, "0:00:01" to 1L,
            "+4" to null, "-1" to null, "4." to null, "1e1" to null,
            "1_0" to null, "4:60" to null, "100:00" to null, "٤" to null, "" to null,
        )
        for ((text, expectedSec) in hoursMatrix) {
            val parsed = IndustrialTime.parseRemoteHours(text)
            if (expectedSec == null) assertNull(parsed, "hours '$text' should be rejected")
            else assertEquals(expectedSec, TimeExact.seconds(assertNotNull(parsed, "hours '$text'")))
        }
    }
}
