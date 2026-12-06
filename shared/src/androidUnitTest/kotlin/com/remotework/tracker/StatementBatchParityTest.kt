package com.remotework.tracker

import android.content.Context
import android.content.SharedPreferences
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Desktop/Android parity of the batch import (release 1.3.5), with the expected values of the desktop app.
 *
 * The FICTIONAL statements of `tools/make_batch_statements.py` (texts in resources/batch) go through
 * [StatementBatch.analyze] and [TrackerRepository.importBatch] exactly as `tools/batch_parity_desktop.py` sends their
 * PDFs through the desktop batch import (own entries typed first, batch 1, then batch 2, every month without an error
 * imported with its warnings confirmed, today = 2026-12-06). `resources/batch/expected-desktop.json` is the output of
 * the desktop run; this test writes the same schema to build/parity/batch-android.json and compares.
 *
 * One difference by design: the desktop puts a month that is over into its history and then warns
 * `replaces_history` when a later statement of that month comes; Android keeps statement months in the daily records
 * (the history only changes with "close month"), so that warning is not expected here.
 */
class StatementBatchParityTest {

    private val store = mutableMapOf<String, String>()

    private fun newRepository(): TrackerRepository {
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

    private val repo = newRepository()
    private val today = LocalDate(2026, 12, 6)

    /** Own entries typed before batch 1 (the same as OWN_ENTRIES of the generator). */
    private val own = listOf(
        listOf("2026-08-04", "09:00", "13:00", "0"),
        listOf("2026-09-01", "08:00", "16:30", "30"),
        listOf("2026-09-16", "08:00", "16:30", "30"),
    )

    private fun resource(path: String): String =
        javaClass.classLoader?.getResource("batch/$path")?.readText()
            ?: File("src/androidUnitTest/resources/batch/$path").readText()

    private fun batchFiles(batch: String, names: List<String>): List<BatchFile> =
        names.map { BatchFile(it, resource("$batch/$it.txt"), sizeBytes = 2_000) }

    private val batch1 = listOf("Notiz.pdf", "TimeStatement_2026-08.pdf", "Zeitnachweis_2026-06_07.pdf",
        "Zeitnachweis_2026-07.pdf", "Zeitnachweis_2026-09_alt.pdf")
    private val batch2 = listOf("Zeitnachweis_20261001.pdf", "Zeitnachweis_2026-09_neu.pdf")

    private fun two(v: Double?): JsonElement = v?.let { JsonPrimitive(IndustrialTime.centiText(Math.round(it * 100), false)) } ?: JsonNull
    private fun str(v: Double?): String = v?.let { IndustrialTime.centiText(Math.round(it * 100), false) } ?: "None"
    private fun issue(i: BatchIssue) = i.code + (i.date?.let { "|$it" } ?: "")
    private fun finding(f: CheckFinding) = "${f.date}|${f.code}|${f.level.name.lowercase()}"

    private fun runAndroid(): JsonObject {
        var state = repo.recalculateMonthlyTotals(TrackerState(
            aktuellerMonat = "Dezember", aktuellesJahr = 2026,
            currentMonthData = MonthData("Dezember", 2026, 40.0, 0.0, 0.0, 0.0, 0.0), currentQuartal = "Q4/2026"))
        for ((day, start, end, pause) in own) {
            state = repo.addWorkEntry(state, day, start, end, pause.toDouble(), null, WorkLocations.REMOTE).state!!
        }
        val batches = buildJsonArray {
            for ((name, files) in listOf("batch1" to batch1, "batch2" to batch2)) {
                val analysis = StatementBatch.analyze(batchFiles(name, files), state, today)
                val chosen = analysis.reports.filter { it.status != BatchStatus.ERROR }
                val result = repo.importBatch(state, chosen, chosen.mapNotNull { it.key }.toSet(), today)
                state = result.state
                add(buildJsonObject {
                    put("reports", buildJsonArray {
                        for (r in analysis.reports) add(buildJsonObject {
                            put("checks", JsonArray(r.findings.map { JsonPrimitive(finding(it)) }))
                            put("errors", JsonArray(r.errors.map { JsonPrimitive(issue(it)) }))
                            put("filename", JsonPrimitive(r.filename))
                            put("key", r.key?.let { JsonPrimitive(it) } ?: JsonNull)
                            put("status", JsonPrimitive(r.status.name.lowercase()))
                            put("summary", r.summary?.let {
                                JsonPrimitive("${it.days}|${it.sessions}|${IndustrialTime.centiText(TimeExact.centiHours(it.netSeconds), false)}|" +
                                    IndustrialTime.centiText(TimeExact.centiHours(it.remoteSeconds), false))
                            } ?: JsonNull)
                            put("warnings", JsonArray(r.warnings.map { JsonPrimitive(issue(it)) }))
                        })
                    })
                    put("results", JsonArray(result.results.map {
                        JsonPrimitive("${it.key}|${if (it.imported) "imported" else "rejected"}|${it.codes.joinToString(",")}|${it.entries}")
                    }))
                })
            }
        }
        val entries = state.dailyRecords.values.flatten().map { e ->
            listOf(e.datum, e.startTime, e.endTime, IndustrialTime.centiText(Math.round(e.pauseMinutes * 100), false),
                TimeExact.centiHours(TimeExact.entryRemoteSeconds(e)).toString(), TimeExact.centiHours(TimeExact.entryNetSeconds(e)).toString(),
                e.location ?: "", e.source ?: "manual").joinToString("|")
        }.sorted()
        val flex = state.gleitzeitSaldo
        return buildJsonObject {
            put("batches", batches)
            put("checks", buildJsonObject {
                for ((k, v) in state.statementChecks.toSortedMap()) put(k, JsonArray(v.findings.map { JsonPrimitive(finding(it)) }))
            })
            put("entries", JsonArray(entries.map { JsonPrimitive(it) }))
            put("flex", JsonPrimitive("${flex?.year}-${flex?.month}|${str(flex?.previous)}|${str(flex?.current)}|${str(flex?.total)}|${flex?.keyDate}"))
            put("trend", JsonArray(state.gleitzeitVerlauf.map {
                JsonPrimitive("${it.jahr}-${it.monat}|${str(it.vorperiode)}|${str(it.aktuell)}|${str(it.gesamt)}")
            }))
        }
    }

    /** The desktop output without `replaces_history` (see the class comment). */
    private fun expected(): JsonElement {
        fun clean(e: JsonElement): JsonElement = when (e) {
            is JsonObject -> JsonObject(e.mapValues { (k, v) ->
                when {
                    k == "warnings" -> JsonArray(v.jsonArray.filter { it.jsonPrimitive.content != "replaces_history" })
                    k == "status" && e["warnings"]?.jsonArray?.all { it.jsonPrimitive.content == "replaces_history" } == true &&
                        e["errors"]?.jsonArray?.isEmpty() == true && v.jsonPrimitive.content == "warning" -> JsonPrimitive("ok")
                    else -> clean(v)
                }
            })
            is JsonArray -> JsonArray(e.map {
                if (it is JsonPrimitive && it.isString && it.content.contains("|imported|")) {
                    val p = it.content.split("|")
                    JsonPrimitive(listOf(p[0], p[1], p[2].split(",").filter { c -> c.isNotEmpty() && c != "replaces_history" }.joinToString(","), p[3]).joinToString("|"))
                } else clean(it)
            })
            else -> e
        }
        return clean(Json.parseToJsonElement(resource("expected-desktop.json")))
    }

    private val pretty = Json { prettyPrint = true }

    @Test
    fun batchImportGivesTheSameResultAsTheDesktop() {
        val actual = runAndroid()
        File("build/parity").mkdirs()
        File("build/parity/batch-android.json").writeText(pretty.encodeToString(JsonElement.serializer(), actual) + "\n")
        val expected = expected().jsonObject
        // section by section, so a difference names its part
        for (key in listOf("entries", "flex", "trend", "checks")) assertEquals(expected[key], actual[key], key)
        val eb = expected["batches"]!!.jsonArray
        val ab = actual["batches"]!!.jsonArray
        for (i in eb.indices) {
            assertEquals(eb[i].jsonObject["results"], ab[i].jsonObject["results"], "results batch ${i + 1}")
            assertEquals(eb[i].jsonObject["reports"], ab[i].jsonObject["reports"], "reports batch ${i + 1}")
        }
        assertEquals(expected, actual)
    }

    @Test
    fun theExpectedValuesNameTheRulesOfTheBatch() {
        // the expected values in plain words (a change of the desktop output shows up here as well)
        val e = expected().jsonObject
        val b1 = e["batches"]!!.jsonArray[0].jsonObject["results"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("2026-07|imported|non_working_day,long_day|25", "2026-09|imported|has_manual_entries|12"), b1)
        val b2 = e["batches"]!!.jsonArray[1].jsonObject["results"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("2026-09|imported||22", "2026-10|imported||22"), b2)        // newer September replaces the older
        assertEquals("2026-10|14.25|0.75|15.00|2026-10-31", e["flex"]!!.jsonPrimitive.content)   // balance of the newest statement
        assertEquals(listOf("2026-07-21|INCOMPLETE_BOOKING|red", "2026-07-21|SYSTEM_MESSAGE|red", "2026-07-22|LONG_GAP|yellow"),
            e["checks"]!!.jsonObject["2026-07"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(70, e["entries"]!!.jsonArray.size)
    }
}
