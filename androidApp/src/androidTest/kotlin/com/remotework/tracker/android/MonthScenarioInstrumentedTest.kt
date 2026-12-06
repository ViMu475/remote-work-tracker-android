package com.remotework.tracker.android

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.remotework.tracker.LocalStorage
import com.remotework.tracker.MonthScenarioData
import com.remotework.tracker.MonthScenarioDriver
import com.remotework.tracker.MonthScenarios
import com.remotework.tracker.ParsedStatement
import com.remotework.tracker.TrackerRepository
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The month scenarios of release 1.3.2 (shared/src/scenarioTest/.../MonthScenarios.kt) on the device: every statement
 * is written as a real PDF and read by the app's PdfParser (PDFBox), the entries go through the repository as the
 * screens do. The state lives in its own preferences file, the app's data is not touched. The snapshots are written to
 * <app files>/scenarios-device.json for the comparison with the desktop and the JVM run. Invented values.
 */
@RunWith(AndroidJUnit4::class)
class MonthScenarioInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** The app's context with its own preferences file: the scenarios never see or change the app's data. */
    private val isolated = object : ContextWrapper(context) {
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
            super.getSharedPreferences("scenario_test_$name", mode)
    }

    private val dir = File(context.cacheDir, "scenario-statements").apply { mkdirs() }
    private var count = 0

    /** A statement as PDF (one text line per row, like the fictional statements of the desktop test). */
    private fun pdf(lines: List<String>): File {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val paint = Paint().apply { textSize = 8f }
        var y = 42f
        for (line in lines) {
            page.canvas.drawText(line, 30f, y, paint)
            y += 13f
        }
        doc.finishPage(page)
        val file = File(dir, "TimeStatement_${count++}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return file
    }

    private fun readPdf(lines: List<String>): ParsedStatement {
        val result = PdfParser(context).parsePdf(Uri.fromFile(pdf(lines)))
        assertEquals("parse errors", emptyList<String>(), result.errors)
        return ParsedStatement(result.entries, result.flexBalance, result.details)
    }

    private fun newDriver(): MonthScenarioDriver {
        isolated.getSharedPreferences("remote_work_tracker", Context.MODE_PRIVATE).edit().clear().commit()
        return MonthScenarioDriver(TrackerRepository(LocalStorage(isolated)), ::readPdf)
    }

    @Test
    fun pdfBoxReadsTheStatementsLikeTheText() {
        for (lines in listOf(MonthScenarioData.P1, MonthScenarioData.P2A, MonthScenarioData.P2B, MonthScenarioData.P5)) {
            val fromPdf = readPdf(lines)
            val fromText = ParsedStatement.fromText(lines.joinToString("\n"))
            assertEquals(fromText.entries, fromPdf.entries)
            assertEquals(fromText.flexBalance, fromPdf.flexBalance)
            assertEquals(fromText.details, fromPdf.details)
        }
    }

    @Test
    fun scenariosOnTheDevice() {
        val snaps = MonthScenarios.all(::newDriver)
        File(context.filesDir, "scenarios-device.json").writeText(MonthScenarios.toJson(mapOf("platform" to "android-device", "snapshots" to snaps)))
        assertEquals(20, snaps.size)
        @Suppress("UNCHECKED_CAST") val month = snaps.getValue("S1.month")["month"] as Map<String, Any?>
        @Suppress("UNCHECKED_CAST") val flex = snaps.getValue("S1.month")["flex"] as Map<String, Any?>
        assertEquals(listOf("33,27", "16,96", "48,64", "10,34"), listOf(month["ist"], month["remote"], month["room"], month["quotaPct"]))
        assertEquals(listOf("13,77", "2026-12-02"), listOf(flex["current"], flex["countedUntil"]))
        @Suppress("UNCHECKED_CAST") val s5 = snaps.getValue("S5.import")["findings"] as List<String>
        assertEquals(4, s5.size)
        isolated.getSharedPreferences("remote_work_tracker", Context.MODE_PRIVATE).edit().clear().commit()
    }
}
