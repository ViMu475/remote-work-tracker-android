package com.remotework.tracker

import android.content.Context
import android.content.SharedPreferences
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Release 1.3.2: the month scenarios of MonthScenarios.kt (December 2026, "today" = 06.12.2026) with the expected
 * numbers worked out by hand, the same as the desktop test tests/test_month_scenarios_132.py. Also writes the
 * snapshots to build/parity/scenarios-android.json for the value-by-value comparison with the desktop. All values
 * are invented.
 */
class MonthScenarioTest {

    private fun newRepository(): TrackerRepository {
        val store = mutableMapOf<String, String>()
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

    private val snaps: Map<String, Map<String, Any?>> by lazy {
        MonthScenarios.all { MonthScenarioDriver(newRepository(), { ParsedStatement.fromText(it.joinToString("\n")) }) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun days(snap: String) = snaps.getValue(snap)["days"] as Map<String, Map<String, Any?>>
    private fun day(snap: String, d: String) = days(snap).getValue(d)
    @Suppress("UNCHECKED_CAST")
    private fun entries(snap: String, d: String) = day(snap, d)["entries"] as List<String>
    @Suppress("UNCHECKED_CAST")
    private fun month(snap: String) = snaps.getValue(snap)["month"] as Map<String, Any?>
    @Suppress("UNCHECKED_CAST")
    private fun flex(snap: String) = snaps.getValue(snap)["flex"] as Map<String, Any?>?
    @Suppress("UNCHECKED_CAST")
    private fun result(snap: String) = snaps.getValue(snap)["result"] as Map<String, Any?>
    @Suppress("UNCHECKED_CAST")
    private fun findings(snap: String) = snaps.getValue(snap)["findings"] as List<String>

    // ---- S1 ----

    @Test
    fun s1_statementThenTypedDays() {
        assertEquals(mapOf("added" to 3, "corrected" to 0, "confirmed" to 0, "errors" to emptyList<String>(), "findings" to emptyList<String>()),
            result("S1.import"))
        assertEquals(listOf("07:30|16:15|1800|29700|29700|remote|pdf||"), entries("S1.month", "2026-12-01"))
        assertEquals("8,25", day("S1.month", "2026-12-01")["iz"])
        assertEquals(listOf("08:00|12:00|0|14400|0|office|pdf||", "12:45|17:00|0|15300|0|office|pdf||"), entries("S1.month", "2026-12-02"))
        assertEquals("8,25", day("S1.month", "2026-12-02")["iz"])
        // remote morning + office afternoon: 30719 s -> 8,53; R 16185 s -> 4,50; B = 8,53 - 4,50 = 4,03 (not 4,04)
        assertEquals(listOf("07:15:30|11:45:15|0|16185|16185|remote|manual||", "12:30|16:47:44|930|14534|0|office|manual||"),
            entries("S1.month", "2026-12-03"))
        assertEquals(listOf(30719L, "8,53", listOf("4,50", "4,03"), "8:31:59"),
            listOf(day("S1.month", "2026-12-03")["netSeconds"], day("S1.month", "2026-12-03")["iz"], day("S1.month", "2026-12-03")["split"],
                day("S1.month", "2026-12-03")["exact"]))
        // mixed entry: 29644 s -> 8,23; remote 4:12:33 = 15153 s -> 4,21; B = 4,02 (the office part alone would be 4,03)
        assertEquals(listOf("07:58:41|16:43:05|1820|29644|15153|mixed|manual||"), entries("S1.month", "2026-12-04"))
        assertEquals(listOf("4,21", "4,02"), day("S1.month", "2026-12-04")["split"])
    }

    @Test
    fun s1_monthAndFlextime() {
        val m = month("S1.month")
        assertEquals(listOf(119763L, 61038L), listOf(m["istSeconds"], m["remoteSeconds"]))
        // remote 61038 s = 16,955 h shows 16,96: the room is 65,60 - 16,96 = 48,64
        assertEquals(listOf("164,00", "65,60", "33,27", "16,96", "10,34", "48,64"),
            listOf(m["soll"], m["maxRemote"], m["ist"], m["remote"], m["quotaPct"], m["room"]))
        val f = flex("S1.month")!!
        assertEquals(listOf("13,77", "0,77", "0,00", "2026-12-02", "07:58:41"),
            listOf(f["current"], f["since"], f["corrections"], f["countedUntil"], f["usualStart"]))
        assertEquals(listOf("2026-12-03 after 0,53", "2026-12-04 after 0,23"), f["changes"])
        assertEquals(listOf("26,23", "40,00", true), listOf(f["room"], f["endBalance"], f["reachable"]))
        @Suppress("UNCHECKED_CAST") val plan = f["plan"] as List<String>
        assertEquals(17, plan.size)
        assertEquals("2026-12-07 9,54 18:15:41", plan.first())
        assertEquals("2026-12-31 5,54 13:30:41", plan.last())
    }

    // ---- S2 / S3 ----

    @Test
    fun s2_typedThenStatements() {
        assertEquals(listOf("8,00", "8,00", "7,76"), days("S2.manual").values.map { it["iz"] })
        assertEquals(1, result("S2.statementA")["confirmed"])
        assertEquals(listOf("2026-12-02: Eigener Eintrag 08:00:17-16:30 weicht vom Nachweis 08:00-16:30 ab – bitte prüfen"),
            result("S2.statementA")["errors"])
        assertEquals(listOf("08:00|16:30|1800|28800|0|office|pdf||"), entries("S2.statementA", "2026-12-01"))
        assertEquals(listOf("08:00:17|16:30|1800|28783|28783|remote|manual||"), entries("S2.statementA", "2026-12-02"))
        assertEquals("4,76", flex("S2.statementA")!!["current"])
        assertEquals(listOf(2, 1, 0), listOf(result("S2.statementB")["added"], result("S2.statementB")["corrected"], result("S2.statementB")["confirmed"]))
        assertEquals(listOf("2026-12-03: Eigener Eintrag 07:45-16:00:30 weicht vom Nachweis 07:45-16:00 ab – bitte prüfen"),
            result("S2.statementB")["errors"])
        assertEquals(listOf("8,25", "8,08", "7,76", "8,42"), days("S2.statementB").values.map { it["iz"] })
        assertEquals(listOf("5,51", "2026-12-04", "0,01"),
            listOf(flex("S2.statementB")!!["current"], flex("S2.statementB")!!["countedUntil"], flex("S2.statementB")!!["corrections"]))
        // the older statement again: corrects its own bookings back, but never the newer balance
        assertEquals(listOf("08:00|16:30|1800|28800|0|office|pdf||"), entries("S2.olderAgain", "2026-12-01"))
        assertEquals(listOf("2026-12-04", "5,51"), listOf(flex("S2.olderAgain")!!["countedUntil"], flex("S2.olderAgain")!!["current"]))
        assertEquals(days("S2.statementB"), days("S2.newerAgain"))
    }

    @Test
    fun s3_editAndDeleteWithSeconds() {
        assertEquals(listOf("07:44:50|16:00|1800|27910|27910|remote|manual||"), entries("S3.editManual", "2026-12-03"))
        assertEquals(listOf("7,75", "0,00", "5,50"),
            listOf(day("S3.editManual", "2026-12-03")["iz"], flex("S3.editManual")!!["corrections"], flex("S3.editManual")!!["current"]))
        assertEquals(listOf("08:10|17:20:30|1800|31230|0|office|pdf|edited|warn"), entries("S3.editImport", "2026-12-04"))
        assertEquals(listOf("8,68", "0,26", "5,76"),
            listOf(day("S3.editImport", "2026-12-04")["iz"], flex("S3.editImport")!!["corrections"], flex("S3.editImport")!!["current"]))
        assertEquals(listOf("2026-12-04 correction 0,26"), flex("S3.editImport")!!["changes"])
        assertEquals(false, days("S3.deleteImport").containsKey("2026-12-04"))
        assertEquals(listOf("5,50", 29700L + 29100L + 27910L), listOf(flex("S3.deleteImport")!!["current"], month("S3.deleteImport")["istSeconds"]))
    }

    // ---- S4 ----

    @Test
    fun s4_edgesInNovember() {
        val d = days("S4.november")
        assertEquals(listOf("8,00", "8,01", "7,09"), listOf("2026-11-16", "2026-11-17", "2026-11-18").map { d.getValue(it)["iz"] })
        assertEquals(listOf("22:15:10|06:05:40|2700|25530|25530|remote|manual||"), entries("S4.november", "2026-11-18"))
        @Suppress("UNCHECKED_CAST")
        val warn = d.mapValues { (it.value["entries"] as List<String>)[0].endsWith("|warn") }
        assertEquals(mapOf("2026-11-16" to false, "2026-11-17" to false, "2026-11-18" to false, "2026-11-19" to true,
            "2026-11-20" to false, "2026-11-23" to true, "2026-11-24" to false, "2026-11-25" to true, "2026-11-26" to false,
            "2026-11-27" to true, "2026-11-30" to false), warn)
        assertEquals(listOf("4,00", "4,25"), d.getValue("2026-11-30")["split"])
        val m = month("S4.november")
        assertEquals(listOf("2026-11", "168,00", "67,20", "79,60", "75,35", "44,85", "-8,15", 286569L, 271267L),
            listOf(m["key"], m["soll"], m["maxRemote"], m["ist"], m["remote"], m["quotaPct"], m["room"], m["istSeconds"], m["remoteSeconds"]))
        assertNull(flex("S4.november"))
    }

    // ---- S5 ----

    @Test
    fun s5_statementCheck() {
        assertEquals(listOf("2026-12-01|ONLY_MORNING", "2026-12-02|NO_BOOKING", "2026-12-03|HOURS_MISMATCH", "2026-12-04|LONG_GAP"),
            result("S5.import")["findings"])
        assertEquals(listOf("2026-12-01|ONLY_MORNING|red|open", "2026-12-02|NO_BOOKING|red|open",
            "2026-12-03|HOURS_MISMATCH|yellow|open", "2026-12-04|LONG_GAP|yellow|open"), findings("S5.import"))
        assertEquals(mapOf("2026-12-01" to "4,50", "2026-12-03" to "8,00", "2026-12-04" to "8,00"), days("S5.import").mapValues { it.value["iz"] })
        assertEquals(listOf("3,00", "5,00"), day("S5.import", "2026-12-04")["split"])
        assertEquals("-5,50", flex("S5.import")!!["current"])
        assertEquals(listOf("2026-12-01|ONLY_MORNING|red|checked", "2026-12-02|NO_BOOKING|red|checked"), findings("S5.fixed").take(2))
        assertEquals(listOf("4,50", "3,76"), day("S5.fixed", "2026-12-01")["split"])
        assertEquals(listOf("11,77", "6,27"), listOf(flex("S5.fixed")!!["corrections"], flex("S5.fixed")!!["current"]))
        assertEquals("2026-12-03|HOURS_MISMATCH|yellow|checked", findings("S5.checked")[2])
        assertEquals("2026-12-03|HOURS_MISMATCH|yellow|open", findings("S5.unchecked")[2])
        assertEquals("2026-12-04|LONG_GAP|yellow|open", findings("S5.editImport")[3])
        assertEquals("13:00|18:20:30|0|19230|0|office|pdf|edited|", entries("S5.editImport", "2026-12-04")[1])
        assertEquals("6,61", flex("S5.editImport")!!["current"])
        assertEquals("2026-12-01|ONLY_MORNING|red|checked", findings("S5.deleteFix")[0])
    }

    // ---- S6 ----

    @Test
    fun s6_monthSwitch() {
        val n = month("S6.november")
        assertEquals(listOf("2026-11", "15,77", "8,01", "4,77", "59,19"), listOf(n["key"], n["ist"], n["remote"], n["quotaPct"], n["room"]))
        assertEquals(month("S1.month"), month("S6.december"))
        assertEquals(days("S1.month"), days("S6.december"))
        assertEquals(flex("S1.month"), flex("S6.december"))
    }

    @Test
    fun writesTheSnapshotsForTheComparisonWithTheDesktop() {
        assertEquals(20, snaps.size)
        val file = File("build/parity/scenarios-android.json")
        file.parentFile.mkdirs()
        file.writeText(MonthScenarios.toJson(mapOf("platform" to "android", "snapshots" to snaps)))
    }
}
