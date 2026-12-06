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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Release 1.3.2 through the repository: entries with seconds are stored canonically, computed to the second and shown
 * with their IZ; the vectors V1-V14 of the shared spec end to end. Also writes the parity file of the vectors
 * (build/parity/parity-android.json). All values are invented.
 */
class SecondsEntryTest {
    private val store = mutableMapOf<String, String>()

    private val repo: TrackerRepository = run {
        val editor = mock(SharedPreferences.Editor::class.java)
        `when`(editor.putString(any(), any())).thenAnswer { store[it.arguments[0] as String] = it.arguments[1] as String; editor }
        `when`(editor.remove(any())).thenAnswer { store.remove(it.arguments[0] as String); editor }
        val prefs = mock(SharedPreferences::class.java)
        `when`(prefs.getString(any(), any())).thenAnswer { store[it.arguments[0] as String] }
        `when`(prefs.edit()).thenReturn(editor)
        val context = mock(Context::class.java)
        `when`(context.getSharedPreferences(any(), anyInt())).thenReturn(prefs)
        TrackerRepository(LocalStorage(context))
    }

    private val day = "2030-03-05"   // a Tuesday

    private fun march() = repo.recalculateMonthlyTotals(
        TrackerState(
            aktuellerMonat = "März", aktuellesJahr = 2030,
            currentMonthData = MonthData("März", 2030, 40.0, 160.0, 64.0, 0.0, 0.0),
            currentQuartal = "Q1/2030", individuelleQuoteProzent = 40.0
        )
    )

    private fun add(s: TrackerState, start: String, end: String, pause: Double, location: String = WorkLocations.REMOTE, remote: Double? = null) =
        repo.addWorkEntry(s, day, start, end, pause, remote, location)

    private fun ok(r: OperationResult): TrackerState = assertNotNull(r.state, "rejected: ${r.error}")

    private fun entries(s: TrackerState) = s.dailyRecords[day] ?: emptyList()

    @Test
    fun v1_storedWithSecondsAndExactNet() {
        val s = ok(add(march(), "08:06:17", "17:21:42", 60.0))
        val e = entries(s).single()
        assertEquals("08:06:17", e.startTime)
        assertEquals("17:21:42", e.endTime)
        assertEquals(60.0, e.pauseMinutes)
        assertEquals(29725L, TimeExact.seconds(e.totalStundenHeute))
        assertEquals(29725.0 / 3600, e.totalStundenHeute)               // not rounded
        assertEquals(29725L, TimeExact.entryNetSeconds(e))
        assertNull(e.pauseWarning)
        assertEquals(826L, IndustrialTime.entryIz(e, entries(s)).centi)
        assertTrue(e.id.startsWith("$day|08:06:17|17:21:42|"))
    }

    @Test
    fun v13_zeroSecondsAreStoredWithoutSeconds() {
        val s = ok(add(march(), "08:05:00", "16:35:00", 30.0))
        val e = entries(s).single()
        assertEquals("08:05", e.startTime)
        assertEquals("16:35", e.endTime)
        assertTrue(e.id.startsWith("$day|08:05|16:35|"))
        // the same time once with, once without seconds is no valid entry
        assertEquals("Ungültige Zeitangabe!", add(march(), "08:00", "08:00:00", 0.0).error)
    }

    @Test
    fun v14_invalidTimesAreRejectedByTheRepository() {
        for (bad in listOf("24:00", "12:60", "12:00:60", "8:00", "٠٨:٠٠")) {
            assertEquals("Ungültige Zeitangabe!", add(march(), bad, "16:00", 30.0).error, bad)
            assertEquals("Ungültige Zeitangabe!", add(march(), "07:00", bad, 30.0).error, bad)
        }
    }

    @Test
    fun v2v3_remoteAndOfficeEntryOfOneDay() {
        var s = ok(add(march(), "07:45:10", "12:00:40", 0.0, WorkLocations.REMOTE))
        s = ok(add(s, "12:30:05", "16:19:52", 0.0, WorkLocations.OFFICE))
        val list = entries(s)
        val v2 = list.first { it.startTime == "07:45:10" }
        val v3 = list.first { it.startTime == "12:30:05" }
        assertEquals(15330L, TimeExact.entryRemoteSeconds(v2))
        assertEquals(0L, TimeExact.entryRemoteSeconds(v3))
        val first = IndustrialTime.entryIz(v2, list)
        assertEquals(809L, first.centi)
        assertEquals("8:05:17", IndustrialTime.durationText(first.seconds))
        assertEquals(426L, first.remoteCenti); assertEquals(383L, first.officeCenti)
        assertEquals(383L, IndustrialTime.entryIz(v3, list).centi)
        assertFalse(IndustrialTime.entryIz(v3, list).first)
        // month totals add the exact seconds
        assertEquals(29117L, TimeExact.seconds(s.currentMonthData.istArbeitszeitLaufend))
        assertEquals(15330L, TimeExact.seconds(s.currentMonthData.istRemoteStundenLaufend))
    }

    @Test
    fun v4_v5_pauseWarningsStoredWithTheEntry() {
        assertNotNull(entries(ok(add(march(), "08:00:00", "14:00:00", 0.0))).single().pauseWarning)
        assertNull(entries(ok(add(march(), "08:00:00", "13:59:59", 0.0))).single().pauseWarning)
        assertNotNull(entries(ok(add(march(), "08:00", "15:00", IndustrialTime.parsePauseMinutes("29:59")!!))).single().pauseWarning)
        assertNull(entries(ok(add(march(), "08:00", "15:00", IndustrialTime.parsePauseMinutes("30:00")!!))).single().pauseWarning)
    }

    @Test
    fun v6_overMidnight() {
        val e = entries(ok(add(march(), "22:00:30", "06:00:15", IndustrialTime.parsePauseMinutes("30:00")!!))).single()
        assertEquals(26985L, TimeExact.entryNetSeconds(e))
        assertEquals(750L, TimeExact.centiHours(TimeExact.entryNetSeconds(e)))
    }

    @Test
    fun v7_halfHundredthRoundsUp() {
        assertEquals(801L, TimeExact.centiHours(TimeExact.entryNetSeconds(entries(ok(add(march(), "08:00:00", "16:30:18", 30.0))).single())))
        assertEquals(800L, TimeExact.centiHours(TimeExact.entryNetSeconds(entries(ok(add(march(), "08:00:00", "16:30:17", 30.0))).single())))
    }

    @Test
    fun v8_mixedEntryWithRemoteClockTime() {
        val e = entries(ok(add(march(), "08:06:17", "17:21:42", 60.0, WorkLocations.MIXED, IndustrialTime.parseRemoteHours("4:00:00")))).single()
        assertEquals(WorkLocations.MIXED, e.location)
        val iz = IndustrialTime.entryIz(e, listOf(e))
        assertEquals(826L, iz.centi); assertEquals(400L, iz.remoteCenti); assertEquals(426L, iz.officeCenti)
    }

    @Test
    fun v9_remoteSecondsAreNotRoundedWhenStored() {
        val e = entries(ok(add(march(), "08:00:00", "17:00:36", 30.0, WorkLocations.MIXED, IndustrialTime.parseRemoteHours("4:15:18")))).single()
        assertEquals(15318.0 / 3600, e.remoteStundenHeute)
        assertEquals(15318L, TimeExact.entryRemoteSeconds(e))
        val iz = IndustrialTime.entryIz(e, listOf(e))
        assertEquals(851L, iz.centi); assertEquals(426L, iz.remoteCenti); assertEquals(425L, iz.officeCenti)
    }

    @Test
    fun remoteAboveNetIsStillAnError() {
        val r = add(march(), "08:00:00", "12:00:00", 0.0, WorkLocations.MIXED, IndustrialTime.parseRemoteHours("4:00:01"))
        assertNull(r.state)
        assertTrue(r.error!!.startsWith("Remote-Stunden"))
        assertNotNull(add(march(), "08:00:00", "12:00:01", 0.0, WorkLocations.MIXED, IndustrialTime.parseRemoteHours("4:00:01")).state)
    }

    @Test
    fun v10_overlapToTheSecond() {
        val s = ok(add(march(), "08:00:00", "12:00:00", 0.0))
        assertNotNull(add(s, "12:00:00", "16:00", 0.0).state)
        val t = ok(add(march(), "08:00", "12:00:01", 0.0))
        val r = add(t, "12:00", "16:00", 0.0)
        assertNull(r.state)
        assertTrue(r.error!!.startsWith("Zeitüberlappung"))
    }

    @Test
    fun v11_pauseMinutesStoredAsMinutes() {
        val e = entries(ok(add(march(), "08:00", "16:30", IndustrialTime.parsePauseMinutes("45:30")!!))).single()
        assertEquals(45.5, e.pauseMinutes)
        assertEquals(30600L - 2730L, TimeExact.entryNetSeconds(e))
    }

    @Test
    fun editingKeepsSecondsAndCanonicalForm() {
        val s = ok(add(march(), "08:00", "16:30", 30.0))
        val id = entries(s).single().id
        val edited = ok(repo.updateEntry(s, id, day, "08:00:15", "16:30:00", 30.0, null, WorkLocations.REMOTE))
        val e = entries(edited).single()
        assertEquals(id, e.id)
        assertEquals("08:00:15", e.startTime)
        assertEquals("16:30", e.endTime)
        assertEquals(28800L - 15L, TimeExact.entryNetSeconds(e))
        // overlap check on edit ignores the entry itself, but not a second neighbour
        val two = ok(add(edited, "16:30", "18:00", 0.0))
        assertNotNull(repo.updateEntry(two, id, day, "08:00", "16:30:01", 30.0, null, WorkLocations.REMOTE).error)
    }

    @Test
    fun csvAndBackupKeepTheStoredTimes() {
        val s = ok(add(march(), "08:06:17", "17:21:42", IndustrialTime.parsePauseMinutes("45:30")!!))
        val csv = repo.generateCsv(s, 2030, 3)
        assertTrue(csv.lines().any { it == "$day,08:06:17,17:21:42,45:30,8.50,8.50" }, csv)
        val restored = repo.deserializeState(repo.serializeState(s))
        assertEquals("08:06:17", restored!!.dailyRecords[day]!!.single().startTime)
        assertNull(repo.restoreState(repo.serializeState(s)).error)
    }

    @Test
    fun v12_minuteEntriesUnchanged() {
        val e = entries(ok(add(march(), "08:00", "16:20", 30.0))).single()
        assertEquals("08:00", e.startTime)
        assertEquals(28200L, TimeExact.entryNetSeconds(e))
        assertEquals(TimeExact.hours(28200), e.totalStundenHeute)
        assertNull(e.pauseWarning)
    }

    @Test
    fun flexAnalysisReadsTimesWithSeconds() {
        val s = ok(add(march(), "05:59:30", "14:00:00", 30.0))
        val row = Flextime.analyzeMonth(s, 2030, 3, kotlinx.datetime.LocalDate(2030, 3, 31)).days.first { it.datum == day }
        assertEquals("05:59:30", row.start)
        assertEquals("14:00", row.end)
        assertTrue(DayFlag.EARLY in row.flags)
        val late = ok(add(march(), "12:00", "20:00:01", 30.0))
        assertTrue(DayFlag.LATE in Flextime.analyzeMonth(late, 2030, 3, kotlinx.datetime.LocalDate(2030, 3, 31)).days.first { it.datum == day }.flags)
        val notLate = ok(add(march(), "12:00", "20:00:00", 30.0))
        assertFalse(DayFlag.LATE in Flextime.analyzeMonth(notLate, 2030, 3, kotlinx.datetime.LocalDate(2030, 3, 31)).days.first { it.datum == day }.flags)
    }

    @Test
    fun latestEndKeepsTheSecondsOfTheStart() {
        assertEquals(FlexMonitor.latestEndSeconds("08:00", 8 * 3600L), FlexMonitor.latestEndSeconds("08:00:00", 8 * 3600L))
        val withSeconds = FlexMonitor.latestEndSeconds("08:00:30", 8 * 3600L)!!
        val plain = FlexMonitor.latestEndSeconds("08:00", 8 * 3600L)!!
        assertEquals("$plain:30", withSeconds)
        assertNull(FlexMonitor.latestEndSeconds("kaputt", 8 * 3600L))
    }

    // ---- parity file ----

    private fun q(v: String) = "\"$v\""

    @Test
    fun writesTheParityFileOfTheVectors() {
        data class Vec(val name: String, val sessions: List<List<Any?>>)  // start, end, pause text, location, remote text
        val vectors = listOf(
            Vec("V1", listOf(listOf("08:06:17", "17:21:42", "60", WorkLocations.REMOTE, null))),
            Vec("V2", listOf(listOf("07:45:10", "12:00:40", "0", WorkLocations.REMOTE, null))),
            Vec("V3", listOf(listOf("12:30:05", "16:19:52", "0", WorkLocations.OFFICE, null))),
            Vec("V2+V3", listOf(listOf("07:45:10", "12:00:40", "0", WorkLocations.REMOTE, null), listOf("12:30:05", "16:19:52", "0", WorkLocations.OFFICE, null))),
            Vec("V4a", listOf(listOf("08:00:00", "14:00:00", "0", WorkLocations.REMOTE, null))),
            Vec("V4b", listOf(listOf("08:00:00", "13:59:59", "0", WorkLocations.REMOTE, null))),
            Vec("V5a", listOf(listOf("08:00", "15:00", "29:59", WorkLocations.REMOTE, null))),
            Vec("V5b", listOf(listOf("08:00", "15:00", "30:00", WorkLocations.REMOTE, null))),
            Vec("V6", listOf(listOf("22:00:30", "06:00:15", "30:00", WorkLocations.REMOTE, null))),
            Vec("V7a", listOf(listOf("08:00:00", "16:30:18", "30", WorkLocations.REMOTE, null))),
            Vec("V7b", listOf(listOf("08:00:00", "16:30:17", "30", WorkLocations.REMOTE, null))),
            Vec("V8", listOf(listOf("08:06:17", "17:21:42", "60", WorkLocations.MIXED, "4:00:00"))),
            Vec("V9", listOf(listOf("08:00:00", "17:00:36", "30", WorkLocations.MIXED, "4:15:18"))),
            Vec("V10a", listOf(listOf("08:00:00", "12:00:00", "0", WorkLocations.REMOTE, null), listOf("12:00:00", "16:00", "0", WorkLocations.REMOTE, null))),
            Vec("V10b", listOf(listOf("08:00", "12:00:01", "0", WorkLocations.REMOTE, null), listOf("12:00", "16:00", "0", WorkLocations.REMOTE, null))),
            Vec("V11", listOf(listOf("08:00", "16:30", "45:30", WorkLocations.REMOTE, null))),
            Vec("V13", listOf(listOf("08:05:00", "16:35:00", "30", WorkLocations.REMOTE, null)))
        )
        val out = StringBuilder("{\n  \"platform\": \"android\",\n  \"vectors\": {\n")
        for ((vi, v) in vectors.withIndex()) {
            var s = march()
            var error: String? = null
            for (x in v.sessions) {
                val r = add(s, x[0] as String, x[1] as String, IndustrialTime.parsePauseMinutes(x[2] as String)!!, x[3] as String,
                    (x[4] as String?)?.let { IndustrialTime.parseRemoteHours(it)!! })
                if (r.state == null) { error = r.error; break }
                s = r.state!!
            }
            val list = entries(s).sortedBy { TimeExact.clockSeconds(it.startTime) }
            val rows = list.map { e ->
                val iz = IndustrialTime.entryIz(e, list)
                val fields = listOf(
                    "\"start\": ${q(e.startTime)}", "\"end\": ${q(e.endTime)}", "\"pauseMinutes\": ${e.pauseMinutes}",
                    "\"pauseSeconds\": ${TimeExact.minuteSeconds(e.pauseMinutes)}",
                    "\"grossSeconds\": ${TimeExact.spanSeconds(e.startTime, e.endTime)}",
                    "\"netSeconds\": ${TimeExact.entryNetSeconds(e)}", "\"remoteSeconds\": ${TimeExact.entryRemoteSeconds(e)}",
                    "\"iz\": ${q(IndustrialTime.centiText(TimeExact.centiHours(TimeExact.entryNetSeconds(e)), true))}",
                    "\"warning\": ${e.pauseWarning != null}",
                    "\"firstOfDay\": ${iz.first}",
                    "\"shown\": ${q(IndustrialTime.centiText(iz.centi, true) + if (!iz.first) " IZ (gestrichelt)" else if (iz.multiple) " IZ Tag" else " IZ")}",
                    "\"shownExact\": ${q(IndustrialTime.durationText(iz.seconds))}"
                )
                "        {" + fields.joinToString(", ") + "}"
            }
            val (dayNet, dayRemote) = IndustrialTime.daySeconds(list)
            val firstIz = IndustrialTime.firstOfDay(list)?.let { IndustrialTime.entryIz(it, list) }
            out.append("    ${q(v.name)}: {\n")
            out.append("      \"error\": ${if (error == null) "null" else "true"},\n")
            out.append("      \"dayNetSeconds\": $dayNet,\n      \"dayRemoteSeconds\": $dayRemote,\n")
            out.append("      \"dayIz\": ${firstIz?.let { q(IndustrialTime.centiText(it.centi, true)) } ?: "null"},\n")
            out.append("      \"split\": ${firstIz?.remoteCenti?.let { "{\"R\": ${q(IndustrialTime.centiText(it, true))}, \"B\": ${q(IndustrialTime.centiText(firstIz.officeCenti!!, true))}}" } ?: "null"},\n")
            out.append("      \"entries\": [\n${rows.joinToString(",\n")}\n      ]\n    }")
            out.append(if (vi < vectors.size - 1) ",\n" else "\n")
        }
        out.append("  }\n}\n")
        val text = out.toString()
        // the vectors of the spec, checked once more on the written values
        assertTrue(text.contains("\"V9\": {\n      \"error\": null,\n      \"dayNetSeconds\": 30636"))
        assertTrue(text.contains("{\"R\": \"4,26\", \"B\": \"4,25\"}"))
        val file = File("build/parity/parity-android.json")
        file.parentFile.mkdirs()
        file.writeText(text)
    }
}
