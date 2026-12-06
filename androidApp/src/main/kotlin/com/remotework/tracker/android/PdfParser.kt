package com.remotework.tracker.android

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.remotework.tracker.BatchFile
import com.remotework.tracker.CheckFinding
import com.remotework.tracker.FlexBalance
import com.remotework.tracker.ParsedWorkEntry
import com.remotework.tracker.SapTimeStatementParser
import com.remotework.tracker.StatementBatch
import com.remotework.tracker.StatementCheck
import com.remotework.tracker.StatementDetails
import java.io.InputStream

data class PdfParseResult(
    val entries: List<ParsedWorkEntry>,
    val errors: List<String>,
    val flexBalance: FlexBalance? = null,
    /** Days and messages of the statement for the statement check (null for other PDFs). */
    val details: StatementDetails? = null,
    /** What the statement check found (shown before importing, the import is never blocked). */
    val findings: List<CheckFinding> = emptyList()
)

class PdfParser(private val context: Context) {

    /** Call from a background thread: the PDFBox resource loader reads assets on first use. */
    fun parsePdf(uri: Uri): PdfParseResult {
        val entries = mutableListOf<ParsedWorkEntry>()
        val errors = mutableListOf<String>()
        var flexBalance: FlexBalance? = null
        var details: StatementDetails? = null
        var findings: List<CheckFinding> = emptyList()

        try {
            PDFBoxResourceLoader.init(context)
            val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
            inputStream?.use { stream ->
                val document = PDDocument.load(stream)
                document.use { doc ->
                    val stripper = PDFTextStripper()
                    val text = stripper.getText(doc)
                    flexBalance = SapTimeStatementParser.parseFlexBalance(text)

                    // Try SAP TimeStatement format first
                    val sapEntries = SapTimeStatementParser.parse(text)
                    details = SapTimeStatementParser.parseDetails(text)?.takeIf { it.days.isNotEmpty() }
                    details?.let { d -> findings = StatementCheck.check(d, sapEntries.filter { it.datum.startsWith(d.monthKey + "-") }) }
                    if (sapEntries.isNotEmpty()) {
                        entries.addAll(sapEntries)
                    } else {
                        // Fall back to generic parsing
                        val lines = text.split("\n")
                        for (line in lines) {
                            val entry = parseWorkLine(line, null)
                            if (entry != null) {
                                entries.add(entry)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            errors.add("PDF Fehler: ${e.message}")
        } catch (e: OutOfMemoryError) {
            // a huge PDF must not take the whole app down
            errors.add("PDF Fehler: Datei zu groß")
        }

        if (entries.isEmpty() && errors.isEmpty()) {
            errors.add("Keine Arbeitszeit-Einträge gefunden")
        }

        return PdfParseResult(entries, errors, flexBalance, details, findings)
    }

    /**
     * One file of the batch import: its name, size and text (the checks are in [StatementBatch]). A file that is no
     * PDF or larger than [StatementBatch.MAX_FILE_BYTES] is not read. Call from a background thread.
     */
    fun readBatchFile(uri: Uri): BatchFile {
        var name = uri.lastPathSegment ?: "?"
        var size: Long? = null
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !c.isNull(it) }?.let { name = c.getString(it) }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
                }
            }
        } catch (e: Exception) {
            // name and size stay unknown; reading the file decides
        }
        val mime = try { context.contentResolver.getType(uri) } catch (e: Exception) { null }
        val isPdf = mime == "application/pdf" || name.endsWith(".pdf", ignoreCase = true)
        if (!isPdf || (size ?: 0L) > StatementBatch.MAX_FILE_BYTES) return BatchFile(name, null, size, isPdf)
        return try {
            PDFBoxResourceLoader.init(context)
            val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                PDDocument.load(stream).use { doc -> PDFTextStripper().getText(doc) }
            }
            BatchFile(name, text, size, true, if (text == null) "no data" else null)
        } catch (e: Exception) {
            BatchFile(name, null, size, true, e.message)
        } catch (e: OutOfMemoryError) {
            BatchFile(name, null, size, true, "out of memory")
        }
    }

    private fun parseWorkLine(line: String, defaultYear: String?): ParsedWorkEntry? {
        // Pattern 1: "DD.MM.YYYY HH:MM HH:MM" or "DD.MM.YYYY HH:MM - HH:MM"
        val pattern1 = Regex("""(\d{2})\.(\d{2})\.(\d{4})\s+(\d{2}:\d{2})\s*-?\s*(\d{2}:\d{2})""")
        val match1 = pattern1.find(line)
        if (match1 != null) {
            val (day, month, year, start, end) = match1.destructured
            val datum = "$year-$month-$day"
            return ParsedWorkEntry(datum, start, end, 30.0, null)
        }

        // Pattern 2: "YYYY-MM-DD HH:MM HH:MM"
        val pattern2 = Regex("""(\d{4}-\d{2}-\d{2})\s+(\d{2}:\d{2})\s*-?\s*(\d{2}:\d{2})""")
        val match2 = pattern2.find(line)
        if (match2 != null) {
            val (datum, start, end) = match2.destructured
            return ParsedWorkEntry(datum, start, end, 30.0, null)
        }

        // Pattern 3: Date with start/end and pause info
        val pattern3 = Regex("""(\d{2})\.(\d{2})\.(\d{4})\s+(\d{2}:\d{2})\s+(\d{2}:\d{2})\s+(\d+)""")
        val match3 = pattern3.find(line)
        if (match3 != null) {
            val (day, month, year, start, end, pause) = match3.destructured
            val datum = "$year-$month-$day"
            return ParsedWorkEntry(datum, start, end, pause.toDoubleOrNull() ?: 30.0, null)
        }

        // Pattern 4: Common German timesheet format "Mo 06.01. 08:00 16:30"
        val pattern4 = Regex("""(?:Mo|Di|Mi|Do|Fr|Sa|So)\s+(\d{2})\.(\d{2})\.\s+(\d{2}:\d{2})\s+(\d{2}:\d{2})""")
        val match4 = pattern4.find(line)
        if (match4 != null) {
            val (day, month, start, end) = match4.destructured
            val year = defaultYear ?: java.time.LocalDate.now().year.toString()
            val datum = "$year-$month-$day"
            return ParsedWorkEntry(datum, start, end, 30.0, null)
        }

        // Pattern 5: Time range like "08:00-16:30" with date before or after
        val pattern5 = Regex("""(\d{2})\.(\d{2})\.(\d{4}).*?(\d{2}):(\d{2})\s*[-–]\s*(\d{2}):(\d{2})""")
        val match5 = pattern5.find(line)
        if (match5 != null) {
            val groups = match5.groupValues
            val datum = "${groups[3]}-${groups[2]}-${groups[1]}"
            val start = "${groups[4]}:${groups[5]}"
            val end = "${groups[6]}:${groups[7]}"
            return ParsedWorkEntry(datum, start, end, 30.0, null)
        }

        return null
    }
}
