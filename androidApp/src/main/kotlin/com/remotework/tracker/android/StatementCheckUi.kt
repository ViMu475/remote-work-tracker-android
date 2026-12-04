package com.remotework.tracker.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.remotework.tracker.CheckFinding
import com.remotework.tracker.CheckLevel
import com.remotework.tracker.TrackerState
import com.remotework.tracker.WorkEntry

// ---- texts and rows (pure, unit-tested) ----

/** One row of the day list: an entry (with the findings of its day on the first entry of the day) or a day without entries. */
internal sealed class DayRow {
    abstract val date: String
    abstract val findings: List<CheckFinding>
    data class Entry(val entry: WorkEntry, override val findings: List<CheckFinding>) : DayRow() {
        override val date: String get() = entry.datum
    }
    data class Placeholder(override val date: String, override val findings: List<CheckFinding>) : DayRow()
}

/**
 * The day list of a month, newest day first: every entry, the findings of a day on its first entry, and a row for each
 * flagged day without entries.
 */
internal fun dayListRows(entries: List<WorkEntry>, findings: List<CheckFinding>): List<DayRow> {
    val byDate = findings.groupBy { it.date }
    val entryDates = entries.map { it.datum }.toSet()
    val rows = ArrayList<DayRow>()
    val shown = HashSet<String>()
    for (e in entries) rows.add(DayRow.Entry(e, if (shown.add(e.datum)) byDate[e.datum] ?: emptyList() else emptyList()))
    for ((date, list) in byDate) if (date !in entryDates) rows.add(DayRow.Placeholder(date, list))
    // stable: entries of one day keep their order
    return rows.sortedByDescending { it.date }
}

/** The findings of the statement month shown on screen ([year]-[month]). */
internal fun monthFindings(state: TrackerState, year: Int, month: Int): List<CheckFinding> =
    state.statementChecks["$year-${month.toString().padStart(2, '0')}"]?.findings ?: emptyList()

/** Days with a red finding that is not checked yet, in the month of the last statement balance (or the newest check). */
internal fun incompleteDayCount(state: TrackerState): Int {
    val saldo = state.gleitzeitSaldo
    val key = if (saldo?.year != null && saldo.month != null) "${saldo.year}-${saldo.month.toString().padStart(2, '0')}"
    else state.statementChecks.keys.maxOrNull() ?: return 0
    val check = state.statementChecks[key] ?: return 0
    return check.open.filter { it.level == CheckLevel.RED }.map { it.date }.toSet().size
}

/** "Nachweis unvollständig: 3 Tage – Gleitzeit kann abweichen", or null when nothing is open. */
internal fun incompleteMonitorText(days: Int, lang: String): String? = when {
    days <= 0 -> null
    days == 1 -> t("check_monitor_one", lang)
    else -> t("check_monitor", lang).format(days)
}

/** Heading of the check in the import dialog: "3 Tage unvollständig" (red days) or "Hinweise zum Nachweis". */
internal fun importCheckHeading(findings: List<CheckFinding>, lang: String): String? {
    if (findings.isEmpty()) return null
    val red = findings.filter { it.level == CheckLevel.RED }.map { it.date }.toSet().size
    return when (red) {
        0 -> t("check_notes", lang)
        1 -> t("check_day_incomplete", lang)
        else -> t("check_days_incomplete", lang).format(red)
    }
}

/** "Mi 25.11.: Gehen fehlt" */
internal fun findingLine(f: CheckFinding, lang: String): String = "${dayLabel(f.date, lang)}: ${f.text(lang)}"

// ---- composables ----

@Composable
internal fun findingColor(f: CheckFinding, acknowledged: Boolean): Color = when {
    acknowledged -> MaterialTheme.colorScheme.outline
    f.level == CheckLevel.RED -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.status.warning
}

/** The strongest colour of a day's findings for the bar on the left (grey once everything is checked). */
@Composable
internal fun dayBarColor(findings: List<CheckFinding>, acknowledged: Set<String>): Color? {
    if (findings.isEmpty()) return null
    val open = findings.filter { it.key !in acknowledged }
    return when {
        open.isEmpty() -> MaterialTheme.colorScheme.outline
        open.any { it.level == CheckLevel.RED } -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.status.warning
    }
}

/** A finding with its icon, reason and the "Geprüft" action (a checked finding is grey; tapping again takes it back). */
@Composable
internal fun FindingRow(f: CheckFinding, acknowledged: Boolean, lang: String, onAck: (CheckFinding, Boolean) -> Unit) {
    val color = findingColor(f, acknowledged)
    Row(
        modifier = Modifier.fillMaxWidth().testTag("finding_${f.date}_${f.code}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            if (acknowledged) Icons.Default.Check else if (f.level == CheckLevel.RED) Icons.Default.Warning else Icons.Default.Info,
            contentDescription = null, tint = color, modifier = Modifier.size(18.dp)
        )
        Text(f.text(lang), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = color, modifier = Modifier.weight(1f))
        TextButton(
            onClick = { onAck(f, !acknowledged) },
            modifier = Modifier.heightIn(min = 48.dp).semantics {
                contentDescription = t("check_ack", lang) + ": " + f.text(lang)
                stateDescription = if (acknowledged) t("switch_on", lang) else t("switch_off", lang)
            }
        ) {
            Text(if (acknowledged) t("check_acked", lang) else t("check_ack", lang), color = if (acknowledged) MaterialTheme.colorScheme.outline else Color.Unspecified)
        }
    }
}

/** Wraps a day card with the coloured bar on the left and the findings of the day below its content. */
@Composable
internal fun FlaggedDay(
    findings: List<CheckFinding>,
    acknowledged: Set<String>,
    lang: String,
    onAck: (CheckFinding, Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    val bar = dayBarColor(findings, acknowledged)
    if (bar == null) { content(); return }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(bar))
        Column(Modifier.weight(1f)) {
            content()
            Column(Modifier.padding(start = 12.dp, end = 4.dp, bottom = 4.dp)) {
                for (f in findings) FindingRow(f, f.key in acknowledged, lang, onAck)
            }
        }
    }
}

/** A flagged day without any entry. */
@Composable
internal fun PlaceholderDayCard(date: String, findings: List<CheckFinding>, acknowledged: Set<String>, lang: String, onAck: (CheckFinding, Boolean) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().testTag("placeholder_$date"), colors = appCardColors()) {
        FlaggedDay(findings, acknowledged, lang, onAck) {
            Column(Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp)) {
                Text(fmtDate(date, lang), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(t("check_no_entry", lang), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The check in the import dialog: heading and one line per finding (date and reason). */
@Composable
internal fun ImportCheckSection(findings: List<CheckFinding>, lang: String) {
    val heading = importCheckHeading(findings, lang) ?: return
    val red = findings.any { it.level == CheckLevel.RED }
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("import_check"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(heading, fontWeight = FontWeight.Bold, color = if (red) MaterialTheme.colorScheme.error else MaterialTheme.status.warning)
        for (f in findings) {
            Text(
                (if (f.level == CheckLevel.RED) "⚠ " else "ⓘ ") + findingLine(f, lang),
                style = MaterialTheme.typography.bodySmall,
                color = findingColor(f, false)
            )
        }
    }
}
