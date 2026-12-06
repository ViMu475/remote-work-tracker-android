package com.remotework.tracker.android

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.remotework.tracker.IndustrialTime
import com.remotework.tracker.WorkEntry

/** Texts of the IZ marks of one entry (release 1.3.2); pure so it can be unit tested. */
internal data class IzTexts(
    /** The value to copy, without unit ("8,26" / "8.26"). */
    val value: String,
    /** The mark as shown ("8,26 IZ Tag"). */
    val mark: String,
    /** "⏱ 8:15:25" */
    val exact: String,
    /** Spoken label of the mark ("Industriezeit 8,26 kopieren"). */
    val copyLabel: String,
    /** Remote / office part of a mixed day (value, spoken label), else null. */
    val remote: Pair<String, String>?,
    val office: Pair<String, String>?,
    /** Bold mark (first entry of the day) or dashed (a further entry). */
    val strong: Boolean
)

internal fun izTexts(entry: WorkEntry, dayEntries: List<WorkEntry>, lang: String): IzTexts {
    val iz = IndustrialTime.entryIz(entry, dayEntries)
    val comma = lang == "de"
    val value = IndustrialTime.centiText(iz.centi, comma)
    val label = if (iz.first && iz.multiple) t("iz_day_label", lang) else t("iz_label", lang)
    return IzTexts(
        value = value,
        mark = "$value $label",
        exact = "⏱ ${IndustrialTime.durationText(iz.seconds)}",
        copyLabel = t("iz_copy", lang).format(value),
        remote = iz.remoteCenti?.let { IndustrialTime.centiText(it, comma).let { v -> v to t("iz_copy_remote", lang).format(v) } },
        office = iz.officeCenti?.let { IndustrialTime.centiText(it, comma).let { v -> v to t("iz_copy_office", lang).format(v) } },
        strong = iz.first
    )
}

/** "08:06:17 - 17:21:42 (Pause 60min)": times as stored, the break with seconds only when it has some. */
internal fun timeLineText(entry: WorkEntry, lang: String, dash: String = " - "): String =
    "${entry.startTime}$dash${entry.endTime} (${t("pause_word", lang)} ${IndustrialTime.pauseText(entry.pauseMinutes)})"

/** Copies [value] to the clipboard and confirms it briefly ("8,26 kopiert"). */
@Composable
private fun rememberCopy(lang: String): (String) -> Unit {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    return { value ->
        clipboard.setText(AnnotatedString(value))
        Toast.makeText(context, t("iz_copied", lang).format(value), Toast.LENGTH_SHORT).show()
    }
}

/** A tappable mark that copies [value]; at least 48 dp touch target, bold or dashed outline. */
@Composable
internal fun IzMark(text: String, value: String, copyLabel: String, strong: Boolean, lang: String, tag: String, onCopy: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    val outline = scheme.primary
    val description = t("iz_desc", lang)
    Box(
        Modifier.heightIn(min = 48.dp).clip(shape)
            .clickable(role = Role.Button, onClickLabel = copyLabel) { onCopy(value) }
            .semantics { contentDescription = copyLabel; stateDescription = description }
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        val base = Modifier.clip(shape)
        val styled = if (strong) base.background(scheme.primaryContainer).border(1.5.dp, outline, shape)
        else base.drawBehind {
            drawRoundRect(
                color = outline, cornerRadius = CornerRadius(8.dp.toPx()),
                style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
            )
        }
        Text(
            text, modifier = styled.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (strong) FontWeight.Bold else FontWeight.SemiBold,
            color = if (strong) scheme.onPrimaryContainer else scheme.primary
        )
    }
}

/**
 * The line "start - end (break)" with the IZ mark and the exact duration next to it, and for a mixed day the split
 * "= 🏠 R + 🏢 B" in its own small line.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryTimeLine(entry: WorkEntry, dayEntries: List<WorkEntry>, lang: String, dash: String = " - ", muted: Boolean = false) {
    val iz = izTexts(entry, dayEntries, lang)
    val copy = rememberCopy(lang)
    val scheme = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
        Text(
            timeLineText(entry, lang, dash), style = MaterialTheme.typography.bodyMedium,
            color = if (muted) scheme.onSurfaceVariant else scheme.onSurface,
            modifier = Modifier.align(Alignment.CenterVertically)
        )
        IzMark(iz.mark, iz.value, iz.copyLabel, iz.strong, lang, "iz_${entry.id}", copy)
        Text(
            iz.exact, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterVertically).semantics {
                contentDescription = t("iz_exact", lang).format(iz.exact.removePrefix("⏱ "))
            }
        )
    }
    if (iz.remote != null && iz.office != null) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("=", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterVertically))
            IzMark("🏠 ${iz.remote.first}", iz.remote.first, iz.remote.second, false, lang, "iz_remote_${entry.id}", copy)
            Text("+", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterVertically))
            IzMark("🏢 ${iz.office.first}", iz.office.first, iz.office.second, false, lang, "iz_office_${entry.id}", copy)
        }
    }
}
