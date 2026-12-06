package com.remotework.tracker

import android.content.Context
import android.content.SharedPreferences
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Level-A cross-platform parity snapshot + TrackerRepository mathematical tests.
 * When RW_MATH_PARITY_OUT is set, writes the exact same JSON schema as desktop `tests/test_deep_math.py`.
 */
class DeepMathParityExportTest {

    @Test
    fun cleanFlexBalanceRoundsCreditedHalfAway() {
        val prefs = mock(SharedPreferences::class.java)
        val context = mock(Context::class.java)
        `when`(context.getSharedPreferences(any(), anyInt())).thenReturn(prefs)
        val repo = TrackerRepository(LocalStorage(context))
        val cleaned = assertNotNull(
            repo.cleanFlexBalance(
                FlexBalance(
                    total = 10.0, year = 2026, month = 3, keyDate = "2026-03-31",
                    credited = mapOf("2026-03-10" to 10.125, "2026-03-11" to 1.005, "2026-03-12" to 0.0049)
                )
            )
        )
        assertEquals(10.13, cleaned.credited["2026-03-10"]!!, 1e-12)
        assertEquals(1.01, cleaned.credited["2026-03-11"]!!, 1e-12)
        assertEquals(0.0, cleaned.credited["2026-03-12"]!!, 1e-12)
    }

    @Test
    fun exportCrossPlatformParitySnapshot() {
        val breakMatrix = listOf(
            "0", "30", "45,5", "45.5", "0,5", ".5", ",5", "45:30", "29:59", "1:00:30", "999:59",
            "+30", "-5", "5.", "1e2", "1_000", "45:60", "٤٥", "", "abc",
        )
        val hoursMatrix = listOf(
            "0", "4", "4,25", "4.25", "0,5", ".5", ",5", "4:15", "4:15:18", "0:00:01",
            "+4", "-1", "4.", "1e1", "1_0", "4:60", "100:00", "٤", "",
        )

        fun mon(total: Double, key: String, td: LocalDate, records: List<WorkEntry> = emptyList()): FlexMonitorResult {
            val st = TrackerState(
                aktuellerMonat = MonthNames.getMonthName(td.monthNumber),
                aktuellesJahr = td.year,
                currentMonthData = MonthData(MonthNames.getMonthName(td.monthNumber), td.year, 40.0, 160.0, 64.0, 0.0, 0.0),
                currentQuartal = TrackerCalculations.getQuartalForMonth(MonthNames.getMonthName(td.monthNumber), td.year),
                dailyRecords = records.groupBy { it.datum },
                sollStundenProTag = 8.0,
                gleitzeitSaldo = FlexBalance(total = total, year = td.year, month = td.monthNumber, keyDate = key),
            )
            return assertNotNull(FlexMonitor.compute(st, td))
        }

        fun flexDaysJson(fd: FlexDaysAlternative?): JsonObject = buildJsonObject {
            put("days", JsonPrimitive(fd!!.days))
            put("end_balance", JsonPrimitive(fd.endBalance))
            put("need", JsonPrimitive(fd.need))
            put("possible", JsonPrimitive(fd.possible))
        }

        fun negJson(n: NegativeInfo?): JsonObject = buildJsonObject {
            put("need", JsonPrimitive(n!!.need))
            put("per_day", n.perDay?.let { JsonPrimitive(it) } ?: JsonNull)
            put("reachable", JsonPrimitive(n.reachable))
            put("status", JsonPrimitive(n.status.name.lowercase()))
        }

        val mixedSnap = WorkEntry(
            "m1", "2026-03-10", "08:00:00", "16:30:00", 30.0,
            TimeExact.hours(28782L), TimeExact.hours(28800L), location = WorkLocations.MIXED
        )
        val mixedKeep = mixedSnap.copy(remoteStundenHeute = TimeExact.hours(28781L))

        val mNegOk = mon(-42.0, "2026-03-29", LocalDate(2026, 3, 31), listOf(
            WorkEntry("1", "2026-03-30", "08:00:12", "16:30:00", 30.0, 0.0, TimeExact.hours(28800L - 12L))
        ))
        val mNegFail = mon(-42.0, "2026-03-29", LocalDate(2026, 3, 31), listOf(
            WorkEntry("1", "2026-03-30", "08:00:18", "16:30:00", 30.0, 0.0, TimeExact.hours(28800L - 18L))
        ))

        val hist = listOf(
            MonthData("Januar", 2026, 40.0, 160.0, 64.0, 57.6, 160.0, quartal = "Q1/2026"),
            MonthData("Februar", 2026, 40.0, 160.0, 64.0, 57.61, 160.0, quartal = "Q1/2026"),
            MonthData("März", 2026, 40.0, 176.0, 70.4, 63.36, 176.0, quartal = "Q1/2026"),
        )
        val flexSer = listOf(
            FlexEntry(2026, 1, aktuell = 1.004, gesamt = 10.125),
            FlexEntry(2026, 2, aktuell = 1.004, gesamt = 11.13),
            FlexEntry(2026, 3, aktuell = 1.004, gesamt = 12.13),
        )
        val rep = FinalReport.build(hist, flexSer).quarters[0]

        val allHolidays = (BavarianHolidays.holidays2025 + BavarianHolidays.holidays2026 +
            BavarianHolidays.holidays2027 + BavarianHolidays.holidays2028 +
            BavarianHolidays.holidays2029 + BavarianHolidays.holidays2030).sorted()

        val snap = buildJsonObject {
            put("centi_neg_8h", JsonArray((0..35).map { JsonPrimitive(TimeExact.centiHours(-28800L - it)) }))
            put("centi_pos_8h", JsonArray((0..35).map { JsonPrimitive(TimeExact.centiHours(28800L + it)) }))
            put("dec31_flex_days", buildJsonObject {
                put("43h_only_dec31", flexDaysJson(mon(43.0, "2026-12-30", LocalDate(2026, 12, 31)).plan.flexDays))
                put("45h_only_dec31", flexDaysJson(mon(45.0, "2026-12-30", LocalDate(2026, 12, 31)).plan.flexDays))
                put("50h_dec30_31", flexDaysJson(mon(50.0, "2026-12-29", LocalDate(2026, 12, 30)).plan.flexDays))
            })
            put("final_report", buildJsonObject {
                put("flex_change", JsonPrimitive(rep.flexChange!!))
                put("flex_end", JsonPrimitive(rep.flexEnd!!))
                put("months_over", JsonPrimitive(rep.monthsOver))
                put("rating", JsonPrimitive(rep.rating.name.lowercase()))
            })
            put("holidays_2025_2030", JsonArray(allHolidays.map { JsonPrimitive(it) }))
            put("latest_end", buildJsonObject {
                put("08:00_6h18s", JsonPrimitive(FlexMonitor.latestEndSeconds("08:00", 6L * 3600L + 18L)!!))
                put("08:00_8h", JsonPrimitive(FlexMonitor.latestEnd("08:00", 8.0)!!))
                put("08:00_9h", JsonPrimitive(FlexMonitor.latestEnd("08:00", 9.0)!!))
                put("08:06:17_8h", JsonPrimitive(FlexMonitor.latestEnd("08:06:17", 8.0)!!))
            })
            put("mixed_cliff", buildJsonObject {
                put("keep_19s", JsonPrimitive(TimeExact.entryRemoteSeconds(mixedKeep)))
                put("snap_18s", JsonPrimitive(TimeExact.entryRemoteSeconds(mixedSnap)))
            })
            put("negative_cliffs", buildJsonObject {
                put("over_12s", negJson(mNegOk.negative))
                put("over_18s", negJson(mNegFail.negative))
            })
            put("nested_breaks", buildJsonArray {
                for (b in TrackerCalculations.assignStatementBreaks(listOf("08:00" to "14:00", "09:00" to "10:00", "14:15" to "16:15"))) {
                    add(JsonPrimitive(b))
                }
            })
            put("parser_break", buildJsonObject {
                for (t in breakMatrix) {
                    val v = IndustrialTime.parsePauseMinutes(t)?.let { TimeExact.minuteSeconds(it) }
                    put(t, if (v == null) JsonNull else JsonPrimitive(v))
                }
            })
            put("parser_hours", buildJsonObject {
                for (t in hoursMatrix) {
                    val v = IndustrialTime.parseRemoteHours(t)?.let { TimeExact.seconds(it) }
                    put(t, if (v == null) JsonNull else JsonPrimitive(v))
                }
            })
            put("pause_warn", buildJsonObject {
                put("29_59", JsonPrimitive(TrackerCalculations.calculateNetHours("08:00", "14:00", 29.0 + 59.0 / 60.0).pauseWarning != null))
                put("29_995", JsonPrimitive(TrackerCalculations.calculateNetHours("08:00", "14:00", 29.995).pauseWarning != null))
            })
            put("soll_seconds", buildJsonObject {
                put("2026-03_8h", JsonPrimitive(TrackerCalculations.sollSecondsMonth(2026, 3, 8.0)))
                put("2026-12_8h", JsonPrimitive(TrackerCalculations.sollSecondsMonth(2026, 12, 8.0)))
                put("2026-12_odd", JsonPrimitive(TrackerCalculations.sollSecondsMonth(2026, 12, TimeExact.hours(28801L))))
                put("2028-02_8h", JsonPrimitive(TrackerCalculations.sollSecondsMonth(2028, 2, 8.0)))
            })
            put("statement_seconds", buildJsonObject {
                for (v in listOf(0.0, 0.0049, 0.005, -0.0049, -0.005, 1.005, 10.125, -10.125, 41.5, -0.01)) {
                    put(v.toString(), JsonPrimitive(TimeExact.statementSeconds(v)))
                }
            })
        }

        val out = System.getenv("RW_MATH_PARITY_OUT")
        if (!out.isNullOrBlank()) {
            File(out).writeText(snap.toString())
        }
    }
}
