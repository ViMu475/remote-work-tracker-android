package com.remotework.tracker.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.remotework.tracker.EntryPreview
import com.remotework.tracker.FlexChange
import com.remotework.tracker.FlexChangeKind
import com.remotework.tracker.FlexMonitor
import com.remotework.tracker.FlexMonitorResult
import com.remotework.tracker.FlexStatus
import com.remotework.tracker.MonthRef
import java.time.format.TextStyle as JavaTextStyle

/**
 * The daily flextime monitor (same texts and rules as the desktop app): balance today, the days counted since the
 * statement, notices (above 40 h the supervisor has to be informed, above 60 h hours are cut off, below -40 h /
 * -60 h), days not recorded yet, and the plan for the open working days of the month with a choice of work /
 * flextime day / leave per day. No forecast, no e-mail.
 */

// ---- texts (pure, unit-tested) ----

/** "±0,00h" for no change, otherwise the signed hours ("+2,00h", "-3,50h"). */
internal fun signedDelta(v: Double, lang: String): String =
    if (kotlin.math.abs(v) < 0.005) "±" + fmtL(0.0, 2, lang) + "h" else signedHours(v, lang)

/** "Mo 16.03." / "Mon 03-16": weekday and day without the year. */
internal fun dayLabel(iso: String, lang: String): String = try {
    java.time.LocalDate.parse(iso).dayOfWeek.getDisplayName(JavaTextStyle.SHORT, localeOf(lang)).trimEnd('.') + " " + shortDate(iso, lang)
} catch (e: Exception) {
    iso
}

internal fun freeKindText(kind: String?, lang: String): String = when (kind) {
    FlexMonitor.FLEX_DAY -> t("fmon_kind_flex_day", lang)
    FlexMonitor.LEAVE -> t("fmon_kind_leave", lang)
    else -> t("fmon_kind_work", lang)
}

/** Why the entry changes the balance: the hours entered and the target or the credited hours of the day. */
internal fun flexReason(p: EntryPreview, lang: String): String {
    if (!p.counted) return t("fmon_reason_not_counted", lang)
    val text = if (p.basisKind == FlexChangeKind.AFTER) t("fmon_reason_soll", lang) else t("fmon_reason_credited", lang)
    return text.format(fmtL(p.net, 2, lang), fmtL(p.basis, 2, lang))
}

/** The line under the entry form: "Gleitzeit nach diesem Eintrag: +41,00h (+2,00h: 10,25 h eingetragen, Soll 8,00 h)". */
internal fun flexPreviewText(p: EntryPreview, lang: String): String {
    val text = t("fmon_preview", lang).format(signedHours(p.after, lang)) + " (${signedDelta(p.change, lang)}: ${flexReason(p, lang)})"
    return if (isOverLimit(p)) text + " – " + t("fmon_preview_over", lang).format(numText(p.limit, lang)) else text
}

internal fun isOverLimit(p: EntryPreview): Boolean = FlexMonitor.isAboveLimit(p)

internal fun flexConfirmText(p: EntryPreview, lang: String): String =
    t("fmon_confirm_over", lang).format(signedHours(p.after, lang), numText(p.limit, lang))

/** " | Gleitzeit +2,00h → +41,00h (…)" after saving or deleting; "" without a monitor before or after. */
internal fun flexSavedNote(before: Double?, after: FlexMonitorResult?, preview: EntryPreview?, lang: String): String {
    if (before == null || after == null) return ""
    val reason = if (preview != null) " (${flexReason(preview, lang)})" else ""
    return " | " + t("fmon_saved", lang).format(signedDelta(after.current - before, lang), signedHours(after.current, lang)) + reason
}

/** "Nachweis (Stichtag 13.03.): +30,00h · seitdem erfasst: +2,00h · …" */
internal fun monitorBreakdown(m: FlexMonitorResult, lang: String): String {
    val parts = ArrayList<String>()
    parts.add(t("fmon_statement", lang).format(shortDate(m.statement.keyDate, lang)) + ": " + signedHours(m.statement.total, lang))
    m.carriedUntil?.let { parts.add(t("fmon_carried", lang).format(shortDate(it, lang)) + ": " + signedHours(m.carried, lang)) }
    if (m.changes.any { it.kind == FlexChangeKind.AFTER }) parts.add(t("fmon_since", lang) + ": " + signedDelta(m.sinceStatement, lang))
    if (kotlin.math.abs(m.corrections) > 0.004) parts.add(t("fmon_corrections", lang) + ": " + signedHours(m.corrections, lang))
    if (kotlin.math.abs(m.flexDaysTaken) > 0.004) parts.add(t("fmon_flex_taken", lang) + ": " + signedHours(m.flexDaysTaken, lang))
    return parts.joinToString(" · ")
}

internal fun changeBasisText(c: FlexChange, lang: String): String =
    if (c.kind == FlexChangeKind.AFTER) t("fmon_basis_soll", lang).format(fmtL(c.soll ?: 0.0, 2, lang))
    else t("fmon_basis_credited", lang).format(fmtL(c.credited ?: 0.0, 2, lang))

/** The first 8 unrecorded days, then "und N weitere". */
internal fun unrecordedText(days: List<String>, lang: String): String {
    val shown = days.take(8).joinToString(", ") { shortDate(it, lang) }
    val more = if (days.size > 8) " " + t("fmon_and_more", lang).format(days.size - 8) else ""
    return t("fmon_unrecorded", lang).format(shown + more)
}

internal fun negativeText(m: FlexMonitorResult, lang: String): String? {
    val n = m.negative ?: return null
    val red = n.status == FlexStatus.RED_NEG
    var text = (if (red) t("fmon_negative_red", lang) else t("fmon_negative", lang)).format(signedHours(m.current, lang))
    if (n.need > 0) {
        text += " " + if (n.reachable && n.perDay != null) t("fmon_negative_need", lang).format(fmtL(n.need, 2, lang), fmtL(n.perDay!!, 2, lang))
        else t("fmon_negative_unreachable", lang).format(fmtL(n.need, 2, lang))
    }
    return text
}

/** The notices of the monitor in the order they are shown: (text, red). */
internal fun monitorNotices(m: FlexMonitorResult, lang: String): List<Pair<String, Boolean>> {
    val out = ArrayList<Pair<String, Boolean>>()
    if (m.mustInform) out.add(t("fmon_must", lang).format(fmtL(m.overBy, 2, lang), numText(m.limit, lang)) to true)
    m.capInfo?.let { out.add(t("fmon_cap_now", lang).format(fmtL(it.overNow, 2, lang), numText(m.cap, lang)) to true) }
    negativeText(m, lang)?.let { out.add(it to (m.negative?.status == FlexStatus.RED_NEG)) }
    m.previousOver?.let {
        out.add(t("fmon_previous_over", lang).format(monthYearText(MonthRef(it.year, it.month), lang), signedHours(it.total, lang), numText(m.limit, lang)) to true)
    }
    if (m.oldStatement) out.add(t("fmon_old_statement", lang).format(fmtDate(m.statement.keyDate, lang), m.statementAgeDays) to false)
    if (m.unrecordedDays.isNotEmpty()) out.add(unrecordedText(m.unrecordedDays, lang) to false)
    return out
}

// ---- the card ----

@Composable
private fun Notice(text: String, red: Boolean, tag: String) {
    val scheme = MaterialTheme.colorScheme
    val st = MaterialTheme.status
    val (bg, fg) = if (red) scheme.errorContainer to scheme.onErrorContainer else st.warningContainer to st.onWarningContainer
    Text(
        "⚠ $text", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = fg,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg).padding(12.dp).testTag(tag)
            .semantics { if (red) liveRegion = LiveRegionMode.Polite }
    )
}

@Composable
private fun KindSelector(datum: String, kind: String?, lang: String, onChange: (String?) -> Unit) {
    var open by rememberSaveable(datum) { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { open = true },
            modifier = Modifier.heightIn(min = 48.dp).testTag("fmon_plan_$datum").semantics {
                contentDescription = t("fmon_col_plan", lang) + " " + dayLabel(datum, lang)
                stateDescription = freeKindText(kind, lang)
            }
        ) { Text(freeKindText(kind, lang), maxLines = 1) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (k in listOf(null, FlexMonitor.FLEX_DAY, FlexMonitor.LEAVE)) {
                DropdownMenuItem(
                    text = { Text(freeKindText(k, lang), fontWeight = if (k == kind) FontWeight.Bold else null) },
                    onClick = { open = false; if (k != kind) onChange(k) }
                )
            }
        }
    }
}

@Composable
private fun PlanRow(datum: String, lines: List<String>, deltaText: String, deltaColor: Color, kind: String?, lang: String, onChange: (String?) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(dayLabel(datum, lang), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Text(deltaText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = deltaColor)
            }
            lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        KindSelector(datum, kind, lang, onChange)
    }
}

@Composable
fun FlexMonitorCard(monitor: FlexMonitorResult?, lang: String, incompleteDays: Int = 0, onFreeDay: (String, String?) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth().testTag("flex_monitor"), colors = appCardColors()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                t("fmon_title", lang), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            // days of the statement with missing bookings: the balance of the statement may be wrong
            incompleteMonitorText(incompleteDays, lang)?.let { Notice(it, true, "fmon_statement_incomplete") }
            if (monitor == null) {
                Text(t("fmon_none", lang), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.testTag("fmon_none"))
            } else {
                FlexMonitorContent(monitor, lang, onFreeDay)
            }
        }
    }
}

@Composable
private fun FlexMonitorContent(m: FlexMonitorResult, lang: String, onFreeDay: (String, String?) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val st = MaterialTheme.status
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val (bg, fg) = flexStatusColors(m.status)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg).padding(12.dp).semantics(mergeDescendants = true) {}
        ) {
            Text(t("fmon_today", lang), style = MaterialTheme.typography.labelMedium, color = fg)
            Text(
                signedHours(m.current, lang), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = fg,
                modifier = Modifier.testTag("fmon_current")
            )
            if (m.status != FlexStatus.OK) Text(flexStatusText(m.status, lang), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = fg)
            if (m.overBy > 0) Text(t("fmon_over_now", lang).format(fmtL(m.overBy, 2, lang)), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = fg)
        }
        Text(monitorBreakdown(m, lang), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        Text(t("fmon_limit_line", lang).format(numText(m.limit, lang)), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)

        // the days counted since the statement (a long list starts folded)
        if (m.changes.isNotEmpty()) {
            var open by rememberSaveable { mutableStateOf<Boolean?>(null) }
            val expanded = open ?: (m.changes.size <= 5)
            Text(
                (if (expanded) "▾ " else "▸ ") + "${t("fmon_changes_title", lang)} (${m.changes.size})",
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { open = !expanded }
                    .padding(vertical = 12.dp).testTag("fmon_changes")
                    .semantics { stateDescription = if (expanded) t("switch_on", lang) else t("switch_off", lang) }
            )
            if (expanded) for (c in m.changes) {
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(dayLabel(c.datum, lang), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                        Text(
                            "${fmtL(c.net, 2, lang)}h ${t("fmon_entered", lang)} · ${changeBasisText(c, lang)}",
                            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant
                        )
                    }
                    Text(
                        signedDelta(c.delta, lang), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                        color = when { c.delta > 0.004 -> st.success; c.delta < -0.004 -> scheme.error; else -> scheme.onSurfaceVariant }
                    )
                }
            }
        }

        monitorNotices(m, lang).forEachIndexed { i, (text, red) -> Notice(text, red, "fmon_notice_$i") }

        // the plan for the open working days
        Text(
            t("fmon_plan_title", lang).format(numText(m.limit, lang)), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 8.dp).semantics { heading() }
        )
        val plan = m.plan
        val rows = (plan.days.map { it.datum to it } + plan.plannedFree.map { it.datum to it }).sortedBy { it.first }
        if (rows.isEmpty()) {
            Text(t("fmon_plan_none", lang), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        } else {
            Column {
                rows.forEachIndexed { i, (datum, row) ->
                    if (i > 0) Divider(color = scheme.outlineVariant)
                    when (row) {
                        is com.remotework.tracker.PlanDay -> PlanRow(
                            datum,
                            listOf(
                                "${t("fmon_col_max", lang)} ${fmtL(row.maxNet, 2, lang)}h",
                                "${t("fmon_col_leave", lang)} ${t("fmon_leave_at", lang).format(row.latestEnd ?: "–", row.start)}"
                            ),
                            "${t("fmon_col_delta", lang)} ${signedHours(row.delta, lang)}",
                            if (row.delta < -0.004) scheme.error else st.success, null, lang
                        ) { onFreeDay(datum, it) }
                        is com.remotework.tracker.PlannedFreeDay -> PlanRow(
                            datum, listOf(freeKindText(row.kind, lang)),
                            "${t("fmon_col_delta", lang)} ${if (row.kind == FlexMonitor.FLEX_DAY) signedHours(-row.soll, lang) else signedDelta(0.0, lang)}",
                            scheme.onSurfaceVariant, row.kind, lang
                        ) { onFreeDay(datum, it) }
                    }
                }
            }
        }
        if (plan.reachable) {
            if (rows.isNotEmpty()) Text(
                t("fmon_plan_end", lang).format(signedHours(plan.endBalance, lang)), style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold, color = if (com.remotework.tracker.TimeExact.centiAbove(plan.endBalance, m.limit)) scheme.error else Color.Unspecified,
                modifier = Modifier.testTag("fmon_plan_end")
            )
        } else {
            Notice(t("fmon_plan_unreachable", lang).format(signedHours(plan.endBalance, lang)), true, "fmon_plan_unreachable")
        }
        plan.flexDays?.takeIf { it.possible }?.let {
            Text(t("fmon_flex_alt", lang).format(it.days, signedHours(it.endBalance, lang)), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
