package com.remotework.tracker.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.remotework.tracker.BatchAnalysis
import com.remotework.tracker.BatchImportResult
import com.remotework.tracker.BatchIssue
import com.remotework.tracker.BatchReport
import com.remotework.tracker.BatchStatus
import com.remotework.tracker.IndustrialTime
import com.remotework.tracker.MonthRef
import com.remotework.tracker.StatementBatch
import com.remotework.tracker.TimeExact

/** The text of an error or warning code of the batch import (codes of [StatementBatch]). */
internal fun batchCodeText(code: String, lang: String): String = when (code) {
    "not_pdf" -> t("bi_not_pdf", lang)
    "file_too_large" -> t("bi_file_too_large", lang)
    "parse_failed" -> t("bi_parse_failed", lang)
    "period_unknown" -> t("bi_period_unknown", lang)
    "period_multi_month" -> t("bi_period_multi_month", lang)
    "no_sessions" -> t("bi_no_sessions", lang)
    "too_many_sessions" -> t("bi_too_many_sessions", lang)
    "future_month" -> t("bi_future_month", lang)
    "future_date" -> t("bi_future_date", lang)
    "invalid_date" -> t("bi_invalid_date", lang)
    "date_outside_month" -> t("bi_date_outside_month", lang)
    "invalid_time" -> t("bi_invalid_time", lang)
    "end_not_after_start" -> t("bi_end_not_after_start", lang)
    "overlap" -> t("bi_overlap", lang)
    "duplicate_month" -> t("bi_duplicate_month", lang)
    "overlaps_existing" -> t("bi_overlaps_existing", lang)
    "invalid_quote" -> t("bi_invalid_quote", lang)
    "period_from_filename" -> t("bi_period_from_filename", lang)
    "non_working_day" -> t("bi_non_working_day", lang)
    "long_day" -> t("bi_long_day", lang)
    "replaces_history" -> t("bi_replaces_history", lang)
    "has_manual_entries" -> t("bi_has_manual_entries", lang)
    StatementBatch.NEEDS_CONFIRMATION -> t("bi_needs_confirmation", lang)
    else -> code
}

/** One line for an issue: "06.07.2026: Buchung an Wochenende/Feiertag", with the detail that helps (other file, hours, count). */
internal fun batchIssueText(issue: BatchIssue, lang: String): String {
    val detail = when (issue.code) {
        "duplicate_month", "has_manual_entries", "too_many_sessions", "period_multi_month" -> issue.detail
        "long_day" -> issue.detail?.let { (if (lang == "de") it.replace('.', ',') else it) + " h" }
        "invalid_time", "end_not_after_start" -> issue.detail
        else -> null
    }
    val text = batchCodeText(issue.code, lang) + (detail?.let { " ($it)" } ?: "")
    return issue.date?.let { "${fmtDate(it, lang)}: $text" } ?: text
}

private fun hoursText(seconds: Long, lang: String) = IndustrialTime.centiText(TimeExact.centiHours(seconds), lang == "de")

/** "3 Dateien, 2 Monate, 43 Tage, 1 Fehler, 2 Warnungen". */
internal fun batchSummaryText(analysis: BatchAnalysis, files: Int, lang: String): String =
    t("batch_summary", lang).format(files, analysis.months, analysis.days, analysis.errorCount, analysis.warningCount)

/** The month of a report in the app language, or "month unknown". */
internal fun batchMonthText(report: BatchReport, lang: String): String =
    if (report.year != null && report.month != null) monthYearText(MonthRef(report.year!!, report.month!!), lang) else t("batch_no_month", lang)

internal fun batchStatusText(status: BatchStatus, lang: String): String = when (status) {
    BatchStatus.OK -> t("batch_status_ok", lang)
    BatchStatus.WARNING -> t("batch_status_warning", lang)
    BatchStatus.ERROR -> t("batch_status_error", lang)
}

/** The message after the batch import: months imported (and rejected), then one line per rejected month. */
internal fun batchImportMessage(result: BatchImportResult, lang: String): String {
    result.error?.let { return if (it == StatementBatch.TOO_MANY_MONTHS) t("batch_too_many_months", lang) else it }
    val head = t("batch_result", lang).format(result.imported) +
        if (result.rejected > 0) t("batch_rejected", lang).format(result.rejected) else ""
    val lines = result.results.filter { !it.imported }.map { r ->
        "${r.key ?: r.filename}: " + r.codes.joinToString(", ") { batchCodeText(it, lang) }
    }
    return (listOf(head) + lines.take(3) + if (lines.size > 3) listOf("…") else emptyList()).joinToString("\n")
}

/**
 * The reports of the batch import: one card per file (month, status as text and colour, summary, errors, warnings,
 * findings of the statement check). Months without errors can be chosen; a month with warnings only after the user
 * ticked "import despite the warning" (that is the confirmation). [onImport] gets the chosen reports and the keys of
 * the confirmed months.
 */
@Composable
fun BatchImportDialog(
    analysis: BatchAnalysis,
    files: Int,
    lang: String,
    onDismiss: () -> Unit,
    onImport: (List<BatchReport>, Set<String>) -> Unit
) {
    val chosen = remember(analysis) {
        mutableStateMapOf<Int, Boolean>().apply {
            analysis.reports.forEachIndexed { i, r -> if (r.status != BatchStatus.ERROR) put(i, r.status == BatchStatus.OK) }
        }
    }
    val selected = analysis.reports.filterIndexed { i, _ -> chosen[i] == true }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("batch_dialog"),
        title = { Text(t("batch_title", lang), modifier = Modifier.semantics { heading() }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(batchSummaryText(analysis, files, lang), style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold, modifier = Modifier.testTag("batch_summary"))
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp).testTag("batch_list"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(analysis.reports) { index, report ->
                        BatchReportCard(report, lang, chosen[index], index) { chosen[index] = it }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(selected, selected.filter { it.status == BatchStatus.WARNING }.mapNotNull { it.key }.toSet()) },
                enabled = selected.isNotEmpty(),
                modifier = Modifier.heightIn(min = ButtonMinHeight).testTag("batch_import_button")
            ) { Text(t("batch_import_button", lang).format(selected.size)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = ButtonMinHeight)) { Text(t("cancel", lang)) }
        }
    )
}

@Composable
private fun BatchReportCard(report: BatchReport, lang: String, chosen: Boolean?, index: Int, onChoose: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tone = when (report.status) {
        BatchStatus.OK -> MaterialTheme.status.success
        BatchStatus.WARNING -> MaterialTheme.status.warning
        BatchStatus.ERROR -> scheme.error
    }
    Card(modifier = Modifier.fillMaxWidth().testTag("batch_item_$index"), colors = appCardColors()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // what the statement is: read as one unit by a screen reader
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(batchMonthText(report, lang), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(report.filename, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                Text(batchStatusText(report.status, lang), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = tone)
                report.summary?.let {
                    Text(t("batch_month_summary", lang).format(it.days, hoursText(it.netSeconds, lang), hoursText(it.remoteSeconds, lang)),
                        style = MaterialTheme.typography.bodySmall)
                }
                for (issue in report.errors) {
                    Text("• " + batchIssueText(issue, lang), style = MaterialTheme.typography.bodySmall, color = scheme.error)
                }
                for (issue in report.warnings) {
                    Text("• " + batchIssueText(issue, lang), style = MaterialTheme.typography.bodySmall)
                }
                if (report.findings.isNotEmpty()) {
                    Text(t("batch_findings", lang).format(report.findings.size), style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold)
                    for (f in report.findings.take(5)) {
                        Text("• ${fmtDate(f.date, lang)}: ${f.text(lang)}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (report.findings.size > 5) Text("…", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (chosen != null) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = ButtonMinHeight)
                        .toggleable(value = chosen, role = Role.Checkbox, onValueChange = onChoose)
                        .testTag("batch_select_$index"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = chosen, onCheckedChange = null)
                    Text(
                        if (report.status == BatchStatus.WARNING) t("batch_select_warning", lang) else t("batch_select", lang),
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

private val importErrorDay = Regex("""^(\d{4}-\d{2}-\d{2}): (.*)$""", RegexOption.DOT_MATCHES_ALL)
private val ownDiffersMonth = Regex("""^Eigener Eintrag (.+) weicht vom Nachweis (.+) ab – Monat nicht übernommen, bitte prüfen$""")
private val ownDiffers = Regex("""^Eigener Eintrag (.+) weicht vom Nachweis (.+) ab – bitte prüfen$""")
private val overlapError = Regex("""^Zeitüberlappung erkannt! (.+) überschneidet sich\.$""")
private val remoteOver = Regex("""^Remote-Stunden \((.+) h\) > Netto \((.+) h\)$""")
private val pdfError = Regex("""^PDF Fehler: (.*)$""", RegexOption.DOT_MATCHES_ALL)

/**
 * The error texts of an import (and of an entry) come from the shared module and the PDF reader in German. They are
 * shown in the app language through the translation tables; a "YYYY-MM-DD: " prefix is kept, unknown texts stay as
 * they are.
 */
internal fun localizeError(text: String, lang: String): String {
    importErrorDay.matchEntire(text)?.let { m -> return "${m.groupValues[1]}: ${localizeError(m.groupValues[2], lang)}" }
    ownDiffersMonth.matchEntire(text)?.let { return t("imp_own_differs_month", lang).format(it.groupValues[1], it.groupValues[2]) }
    ownDiffers.matchEntire(text)?.let { return t("imp_own_differs", lang).format(it.groupValues[1], it.groupValues[2]) }
    overlapError.matchEntire(text)?.let { return t("err_overlap", lang).format(it.groupValues[1]) }
    remoteOver.matchEntire(text)?.let {
        fun n(s: String) = if (lang == "de") s.replace('.', ',') else s
        return t("err_remote_over", lang).format(n(it.groupValues[1]), n(it.groupValues[2]))
    }
    if (text == "PDF Fehler: Datei zu groß") return t("pdf_too_large", lang)
    pdfError.matchEntire(text)?.let { return t("pdf_error", lang).format(it.groupValues[1]) }
    return when (text) {
        "Arbeitszeitprotokollierung an einem Feiertag ist nicht zulässig." -> t("err_holiday", lang)
        "Arbeitszeitprotokollierung an Sonntagen ist nicht zulässig." -> t("err_sunday", lang)
        "Arbeitszeitprotokollierung an Samstagen ist nur bei genehmigter Mehrarbeit erlaubt." -> t("err_saturday", lang)
        "Ungültiges Datumsformat." -> t("err_date_format", lang)
        "Ungültige Zeitangabe!" -> t("err_time", lang)
        "Ungültige Pause!" -> t("err_pause", lang)
        "Ungültiger Arbeitsort" -> t("err_location", lang)
        "Ungültige Remote-Stunden!" -> t("err_remote", lang)
        "Remote-Stunden fehlen (gemischter Tag)" -> t("err_remote_missing", lang)
        "Keine Arbeitszeit-Einträge gefunden" -> t("pdf_no_work_entries", lang)
        else -> text
    }
}
