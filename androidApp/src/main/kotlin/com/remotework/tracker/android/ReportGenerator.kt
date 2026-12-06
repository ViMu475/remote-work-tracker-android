package com.remotework.tracker.android

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.remotework.tracker.CheckFinding
import com.remotework.tracker.CheckLevel
import com.remotework.tracker.MonthData
import com.remotework.tracker.WorkEntry
import java.io.File

/** The texts of the monthly report in German (comma, 04.11.2030) or English (point, 04/11/2030). */
internal object ReportTexts {
    private val de = mapOf(
        "title" to "Monatsbericht", "soll" to "Soll-Stunden", "ist" to "Ist Arbeitszeit", "remote" to "Ist Remote",
        "max" to "Max Remote", "quota" to "Quote", "date" to "Datum", "start" to "Start", "end" to "Ende",
        "pause" to "Pause", "remoteCol" to "Remote", "total" to "Gesamt", "file" to "Monatsbericht",
        "openItems" to "Offene Punkte im Nachweis"
    )
    private val en = mapOf(
        "title" to "Monthly report", "soll" to "Target hours", "ist" to "Actual working time", "remote" to "Actual remote",
        "max" to "Max remote", "quota" to "Quota", "date" to "Date", "start" to "Start", "end" to "End",
        "pause" to "Break", "remoteCol" to "Remote", "total" to "Total", "file" to "Monthly_report",
        "openItems" to "Open items in the statement"
    )

    fun text(key: String, lang: String): String = (if (lang == "en") en else de).getValue(key)

    fun title(monthData: MonthData, lang: String) = "${text("title", lang)} ${monthNameText(monthData.monat, lang)} ${monthData.jahr}"

    fun summary(monthData: MonthData, lang: String): List<String> = listOf(
        "${text("soll", lang)}: ${fmtL(monthData.sollStundenGesamt, 2, lang)}h",
        "${text("ist", lang)}: ${fmtL(monthData.istArbeitszeitLaufend, 2, lang)}h",
        "${text("remote", lang)}: ${fmtL(monthData.istRemoteStundenLaufend, 2, lang)}h",
        "${text("max", lang)}: ${fmtL(monthData.maxRemoteStunden, 2, lang)}h",
        "${text("quota", lang)}: ${fmtL(monthData.individuelleQuote, 1, lang)}%"
    )

    fun header(lang: String): List<String> = listOf("date", "start", "end", "pause", "remoteCol", "total").map { text(it, lang) }

    fun row(entry: WorkEntry, lang: String): List<String> = listOf(
        date(entry.datum, lang), entry.startTime, entry.endTime, pauseCell(entry.pauseMinutes),
        "${fmtL(entry.remoteStundenHeute, 2, lang)}h", "${fmtL(entry.totalStundenHeute, 2, lang)}h"
    )

    /** The break: "30 min" for whole minutes, "45:30 min" with seconds (release 1.3.2). */
    fun pauseCell(pauseMinutes: Double): String {
        val sec = com.remotework.tracker.TimeExact.minuteSeconds(pauseMinutes)
        return if (sec % 60 == 0L) "${sec / 60} min" else "${sec / 60}:${(sec % 60).toString().padStart(2, '0')} min"
    }

    /** 2030-11-04 → 04.11.2030 (German) or 04/11/2030 (English); anything else unchanged. */
    fun date(iso: String, lang: String): String {
        val p = iso.split("-")
        if (p.size != 3) return iso
        return if (lang == "en") "${p[2]}/${p[1]}/${p[0]}" else "${p[2]}.${p[1]}.${p[0]}"
    }

    /**
     * The section "Offene Punkte im Nachweis" / "Open items in the statement": heading and one line per finding not
     * marked as checked ("25.11.2030: Gehen fehlt"); empty when nothing is open.
     */
    fun openItems(findings: List<CheckFinding>, lang: String): List<String> {
        if (findings.isEmpty()) return emptyList()
        return listOf(text("openItems", lang)) + findings.sortedBy { it.date }.map { f ->
            (if (f.level == CheckLevel.RED) "! " else "? ") + "${date(f.date, lang)}: ${f.text(lang)}"
        }
    }

    fun fileName(monthData: MonthData, lang: String) =
        "${text("file", lang)}_${monthNameText(monthData.monat, lang)}_${monthData.jahr}.pdf"
}

object ReportGenerator {
    fun generateMonthlyPdf(
        context: Context,
        monthData: MonthData,
        entries: List<WorkEntry>,
        lang: String = "de",
        /** Findings of the statement check not marked as checked: listed at the end as open items. */
        openFindings: List<CheckFinding> = emptyList()
    ): File {
        val document = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4
            var page = document.startPage(pageInfo)
            var canvas = page.canvas
            var yPos = 50f

            val titlePaint = Paint().apply { textSize = 20f; color = Color.BLACK; isFakeBoldText = true }
            val headerPaint = Paint().apply { textSize = 12f; color = Color.DKGRAY; isFakeBoldText = true }
            val textPaint = Paint().apply { textSize = 11f; color = Color.BLACK }
            val linePaint = Paint().apply { color = Color.LTGRAY; strokeWidth = 1f }

            // Title
            canvas.drawText(ReportTexts.title(monthData, lang), 40f, yPos, titlePaint)
            yPos += 35f

            // Summary
            for (line in ReportTexts.summary(monthData, lang)) {
                canvas.drawText(line, 40f, yPos, textPaint)
                yPos += 18f
            }
            yPos += 12f

            // Line
            canvas.drawLine(40f, yPos, 555f, yPos, linePaint)
            yPos += 20f

            // Table header
            val columns = listOf(40f, 160f, 230f, 300f, 370f, 450f)
            ReportTexts.header(lang).forEachIndexed { i, label -> canvas.drawText(label, columns[i], yPos, headerPaint) }
            yPos += 5f
            canvas.drawLine(40f, yPos, 555f, yPos, linePaint)
            yPos += 15f

            // Entries
            val sortedEntries = entries.sortedBy { it.datum }
            for (entry in sortedEntries) {
                if (yPos > 790f) {
                    document.finishPage(page)
                    val newPageInfo = PdfDocument.PageInfo.Builder(595, 842, document.pages.size + 1).create()
                    page = document.startPage(newPageInfo)
                    canvas = page.canvas
                    yPos = 50f
                }
                ReportTexts.row(entry, lang).forEachIndexed { i, cell -> canvas.drawText(cell, columns[i], yPos, textPaint) }
                yPos += 16f
            }

            // open items of the statement check
            val openItems = ReportTexts.openItems(openFindings, lang)
            if (openItems.isNotEmpty()) {
                yPos += 20f
                openItems.forEachIndexed { i, line ->
                    if (yPos > 790f) {
                        document.finishPage(page)
                        page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, document.pages.size + 1).create())
                        canvas = page.canvas
                        yPos = 50f
                    }
                    canvas.drawText(line, 40f, yPos, if (i == 0) headerPaint else textPaint)
                    yPos += if (i == 0) 20f else 16f
                }
            }

            document.finishPage(page)

            val file = newExportFile(context, ReportTexts.fileName(monthData, lang))
            file.outputStream().use { document.writeTo(it) }
            return file
        } finally {
            document.close()
        }
    }
}
