package com.remotework.tracker.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.remotework.tracker.CheckFinding
import com.remotework.tracker.CheckLevel
import com.remotework.tracker.FlexEntry
import com.remotework.tracker.FlexMonitorResult
import com.remotework.tracker.FlexStatus
import com.remotework.tracker.MonthData
import com.remotework.tracker.TimeExact
import com.remotework.tracker.TrackerCalculations
import com.remotework.tracker.WorkEntry
import com.remotework.tracker.WorkLocations
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle as JavaTextStyle

/**
 * Start page "Übersicht" of design direction 2 (dashboard, 1.3.0): week strip with coloured day dots, tiles
 * "Gleitzeit heute" (sparkline) and "Remote-Quote" (ring with a mark at the user's quota), a small stat row,
 * the open points of the statement check and the latest entries. Charts are drawn with Compose Canvas.
 */

// ---- pure helpers (unit-tested) ----

/** What the dot of a day in the week strip shows (an open finding wins over the location). */
internal enum class DayDot { REMOTE, OFFICE, MIXED, RED, YELLOW, EMPTY, FUTURE }

internal data class StripDay(
    val date: String,
    val day: Int,
    val weekday: String,
    val dot: DayDot,
    val isToday: Boolean,
    val hasEntry: Boolean
)

internal fun dayDot(entries: List<WorkEntry>, findings: List<CheckFinding>, acknowledged: Set<String>, future: Boolean): DayDot {
    val open = findings.filter { it.key !in acknowledged }
    if (open.any { it.level == CheckLevel.RED }) return DayDot.RED
    if (open.any { it.level == CheckLevel.YELLOW }) return DayDot.YELLOW
    if (entries.isEmpty()) return if (future) DayDot.FUTURE else DayDot.EMPTY
    val locations = entries.map { WorkLocations.of(it) }.toSet()
    return when (locations) {
        setOf(WorkLocations.OFFICE) -> DayDot.OFFICE
        setOf(WorkLocations.REMOTE) -> DayDot.REMOTE
        else -> DayDot.MIXED
    }
}

/**
 * The days of the week strip for [year]-[month]: every working day (Monday to Friday, no holiday) plus every other
 * day that has an entry or a finding, in date order.
 */
internal fun weekStripDays(
    year: Int, month: Int, today: LocalDate,
    entries: List<WorkEntry>, findings: List<CheckFinding>, acknowledged: Set<String>, lang: String
): List<StripDay> {
    val ym = try { YearMonth.of(year, month) } catch (e: Exception) { return emptyList() }
    val byDate = entries.groupBy { it.datum }
    val findingsByDate = findings.groupBy { it.date }
    return (1..ym.lengthOfMonth()).mapNotNull { d ->
        val date = ym.atDay(d)
        val iso = date.toString()
        val dayEntries = byDate[iso] ?: emptyList()
        val dayFindings = findingsByDate[iso] ?: emptyList()
        val workday = date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY &&
            TrackerCalculations.isValidWorkingDay(iso).isValid
        if (!workday && dayEntries.isEmpty() && dayFindings.isEmpty()) return@mapNotNull null
        StripDay(
            date = iso, day = d,
            weekday = date.dayOfWeek.getDisplayName(JavaTextStyle.SHORT, localeOf(lang)).trimEnd('.'),
            dot = dayDot(dayEntries, dayFindings, acknowledged, date.isAfter(today)),
            isToday = date == today,
            hasEntry = dayEntries.isNotEmpty()
        )
    }
}

/** First visible chip so that today (or the last past day) is the sixth chip, as in the design. */
internal fun stripStartIndex(days: List<StripDay>, today: LocalDate, visibleBefore: Int = 5): Int {
    val iso = today.toString()
    val idx = days.indexOfLast { it.date <= iso }
    return if (idx < 0) 0 else (idx - visibleBefore).coerceAtLeast(0)
}

/** Colour token (ARGB) of a day dot. */
internal fun dotColor(dot: DayDot, p: Palette): Long = when (dot) {
    DayDot.REMOTE, DayDot.MIXED -> p.remoteDot
    DayDot.OFFICE -> p.officeDot
    DayDot.RED -> p.error
    DayDot.YELLOW -> p.warning
    DayDot.EMPTY, DayDot.FUTURE -> p.outline
}

/** Background and text colour (ARGB) of a day chip: today is filled, flagged days are red/yellow. */
internal fun chipColors(dot: DayDot, isToday: Boolean, p: Palette): Pair<Long, Long> = when {
    isToday -> p.primary to p.onPrimary
    dot == DayDot.RED -> p.errorContainer to p.onErrorContainer
    dot == DayDot.YELLOW -> p.warningContainer to p.onWarningContainer
    else -> p.surface to p.onSurface
}

internal data class SparkPoint(val x: Float, val y: Float)

/** The flextime trend for the sparkline: balance at the end of each statement month, then today's balance. */
internal fun flexTrendValues(series: List<FlexEntry>, current: Double?, max: Int = 12): List<Double> =
    (series.mapNotNull { it.gesamt } + listOfNotNull(current)).takeLast(max)

/** Normalised points (x and y in 0..1, y = 0 at the top) of a sparkline; a flat line sits in the middle. */
internal fun sparklinePoints(values: List<Double>): List<SparkPoint> {
    val v = values.filter { it.isFinite() }
    if (v.isEmpty()) return emptyList()
    if (v.size == 1) return listOf(SparkPoint(1f, 0.5f))
    val min = v.min()
    val range = v.max() - min
    return v.mapIndexed { i, value ->
        SparkPoint(i.toFloat() / (v.size - 1), if (range < 1e-9) 0.5f else (1 - (value - min) / range).toFloat())
    }
}

/** Share of a full ring for a percentage (0..1, NaN and negatives give 0, above 100 % a full ring). */
internal fun ringFraction(percent: Double): Float =
    if (percent.isNaN() || percent <= 0) 0f else (percent / 100.0).coerceAtMost(1.0).toFloat()

/** Traffic light of the remote quota: the remote hours left in the month at two decimals (see remainingLevel). */
internal fun quotaLevel(data: MonthData): RemainingLevel = remainingLevel(remainingRemoteHours(data))

/**
 * Remote hours left in the month (negative when over the quota): the limit minus the remote hours, both as shown with
 * two decimals ("like SAP", 0.01 h = 36 s), so the traffic light and the shown numbers agree. 70.4 h limit and
 * 70.4 h + 12 s used (shown 70.40) leave 0.00 h (not over); 70.4 h + 18 s (70.41) leaves -0.01 h (over).
 */
internal fun remainingRemoteHours(data: MonthData): Double =
    (TimeExact.centiHours(TimeExact.seconds(data.maxRemoteStunden)) - TimeExact.centiHours(TimeExact.seconds(data.istRemoteStundenLaufend))) / 100.0

/** "+12,5", "-3,25", "0": at most two decimals, sign for positive values. */
internal fun signedShort(v: Double, lang: String): String = (if (v > 0.004) "+" else "") + numText(v, lang)

internal fun flexLightText(status: FlexStatus?, lang: String): String = when (status) {
    FlexStatus.OK -> t("light_ok", lang)
    FlexStatus.YELLOW_POS -> t("light_yellow_pos", lang)
    FlexStatus.RED_POS -> t("light_red_pos", lang)
    FlexStatus.YELLOW_NEG -> t("light_yellow_neg", lang)
    FlexStatus.RED_NEG -> t("light_red_neg", lang)
    null -> ""
}

internal fun quotaLightText(level: RemainingLevel, lang: String): String = when (level) {
    RemainingLevel.OK -> t("light_ok", lang)
    RemainingLevel.LOW -> t("light_yellow_pos", lang)
    RemainingLevel.OVER_QUOTA -> t("quota_over", lang)
}

internal fun dotText(dot: DayDot, lang: String): String = when (dot) {
    DayDot.REMOTE -> t("remote_count", lang)
    DayDot.OFFICE -> t("badge_office", lang)
    DayDot.MIXED -> t("badge_mixed", lang)
    DayDot.RED -> t("dot_red", lang)
    DayDot.YELLOW -> t("dot_yellow", lang)
    DayDot.EMPTY -> t("check_no_entry", lang)
    DayDot.FUTURE -> t("dot_future", lang)
}

/** Spoken text of a day chip: "Di 19.11.: unvollständig, heute". */
internal fun chipDescription(day: StripDay, lang: String): String =
    "${dayLabel(day.date, lang)}: ${dotText(day.dot, lang)}" + if (day.isToday) ", ${t("today", lang)}" else ""

internal fun ringDescription(data: MonthData, lang: String): String = t("ring_desc", lang).format(
    numText(data.tatsaechlicheRemoteQuote, lang), numText(data.individuelleQuote, lang),
    numText(remainingRemoteHours(data).coerceAtLeast(0.0), lang),
    quotaLightText(quotaLevel(data), lang)
)

internal fun sparkDescription(values: List<Double>, lang: String): String =
    if (values.isEmpty()) "" else t("spark_desc", lang).format(
        values.size, signedShort(values.min(), lang), signedShort(values.max(), lang), signedShort(values.last(), lang)
    )

/** The previous / next month; [delta] is -1 or +1. */
internal fun shiftMonth(year: Int, month: Int, delta: Int): Pair<Int, Int> {
    val ym = YearMonth.of(year, month).plusMonths(delta.toLong())
    return ym.year to ym.monthValue
}

/** Months the switcher may show: from the earliest month with entries (or today) to the latest (or today). */
internal fun monthBounds(available: List<Pair<Int, Int>>, today: LocalDate, current: Pair<Int, Int>): Pair<Pair<Int, Int>, Pair<Int, Int>> {
    val all = available + listOf(today.year to today.monthValue, current)
    val order = compareBy<Pair<Int, Int>>({ it.first }, { it.second })
    return all.minWith(order) to all.maxWith(order)
}

internal fun monthLess(a: Pair<Int, Int>, b: Pair<Int, Int>): Boolean = a.first < b.first || (a.first == b.first && a.second < b.second)

// ---- icons (paths of the Material icons that are not in the bundled core set) ----

private fun icon(name: String, path: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(addPathNodes(path), fill = SolidColor(Color.Black)).build()

/**
 * Path of the overview icon. A symmetric grid on purpose: the earlier Material "dashboard" icon (four rectangles of
 * different size, turned around the centre) could be read as an offensive symbol.
 */
internal const val OVERVIEW_ICON_PATH =
    "M3,3v8h8V3H3zM9,9H5V5h4V9zM3,13v8h8v-8H3zM9,19H5v-4h4V19zM13,3v8h8V3H13zM19,9h-4V5h4V9zM13,13v8h8v-8H13zM19,19h-4v-4h4V19z"

internal object AppIcons {
    /** Overview: four equal squares in a plain 2 x 2 grid (Material "grid_view", like the desktop sidebar). */
    val Overview by lazy { icon("Overview", OVERVIEW_ICON_PATH) }
    val Entries by lazy { icon("Entries", "M3,13h2v-2L3,11v2zM3,17h2v-2L3,15v2zM3,9h2L5,7L3,7v2zM7,13h14v-2L7,11v2zM7,17h14v-2L7,15v2zM7,7v2h14L21,7L7,7z") }
    val BarChart by lazy { icon("BarChart", "M5,9.2h3L8,19L5,19zM10.6,5h2.8v14h-2.8zM16.2,13L19,13v6h-2.8z") }
    val Description by lazy {
        icon("Description", "M14,2L6,2c-1.1,0 -1.99,0.9 -1.99,2L4,20c0,1.1 0.89,2 1.99,2L18,22c1.1,0 2,-0.9 2,-2L20,8l-6,-6zM16,18L8,18v-2h8v2zM16,14L8,14v-2h8v2zM13,9L13,3.5L18.5,9L13,9z")
    }
    val Business by lazy {
        icon(
            "Business",
            "M12,7L12,3L2,3v18h20L22,7L12,7zM6,19L4,19v-2h2v2zM6,15L4,15v-2h2v2zM6,11L4,11L4,9h2v2zM6,7L4,7L4,5h2v2zM10,19L8,19v-2h2v2zM10,15L8,15v-2h2v2zM10,11L8,11L8,9h2v2zM10,7L8,7L8,5h2v2zM20,19h-8v-2h2v-2h-2v-2h2v-2h-2L12,9h8v10zM18,11h-2v2h2v-2zM18,15h-2v2h2v-2z"
        )
    }
}

// ---- composables ----

private val TileShape = RoundedCornerShape(20.dp)

@Composable
private fun palette(): Palette = LocalPalette.current

@Composable
private fun Tile(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = modifier.let { m -> if (onClick != null) m.clip(TileShape).clickable(role = Role.Button, onClick = onClick) else m },
        shape = TileShape,
        colors = appCardColors(),
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(Modifier.padding(14.dp)) { content() }
    }
}

/** A pill "● Grün · im Rahmen": colour plus text, never colour alone. */
@Composable
internal fun LightPill(text: String, container: Color, content: Color, dot: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(container).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = content, maxLines = 2)
    }
}

@Composable
private fun levelColors(level: RemainingLevel): Triple<Color, Color, Color> {
    val s = MaterialTheme.status
    val scheme = MaterialTheme.colorScheme
    return when (level) {
        RemainingLevel.OK -> Triple(s.successContainer, s.onSuccessContainer, s.success)
        RemainingLevel.LOW -> Triple(s.warningContainer, s.onWarningContainer, s.warning)
        RemainingLevel.OVER_QUOTA -> Triple(scheme.errorContainer, scheme.onErrorContainer, scheme.error)
    }
}

@Composable
private fun flexDotColor(status: FlexStatus?): Color = when (status) {
    FlexStatus.OK -> MaterialTheme.status.success
    FlexStatus.YELLOW_POS, FlexStatus.YELLOW_NEG -> MaterialTheme.status.warning
    FlexStatus.RED_POS, FlexStatus.RED_NEG -> MaterialTheme.colorScheme.error
    null -> MaterialTheme.colorScheme.outline
}

/** Horizontal strip of the days of the month with a coloured dot each; tapping a day opens its entry (or a new one). */
@Composable
internal fun WeekStrip(days: List<StripDay>, today: LocalDate, lang: String, onDay: (StripDay) -> Unit) {
    if (days.isEmpty()) return
    val p = palette()
    // a plain scrolling row (at most 23 chips): no lazy reuse pool that would keep old chips in the accessibility tree
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val start = stripStartIndex(days, today)
    LaunchedEffect(start, days.size) {
        // wait for the first layout (maxValue is 0 before), then show today as the sixth chip
        snapshotFlow { scroll.maxValue }.first { it > 0 }
        scroll.scrollTo(with(density) { (start * (48 + 6)).dp.roundToPx() })
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(scroll).testTag("week_strip"),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // the key holds everything the spoken description depends on: with Compose UI 1.5 a changed semantics lambda
        // alone does not refresh the accessibility tree, a new chip does
        for (day in days) key(day.date, day.dot, day.isToday) {
            val (bg, fg) = chipColors(day.dot, day.isToday, p)
            val dot = if (day.isToday) Color(p.onPrimary) else Color(dotColor(day.dot, p))
            val hollow = day.dot == DayDot.EMPTY || day.dot == DayDot.FUTURE
            Column(
                Modifier
                    .widthIn(min = 48.dp)
                    .width(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(bg))
                    .then(if (bg == p.surface) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)) else Modifier)
                    .clickable(role = Role.Button) { onDay(day) }
                    .semantics {
                        contentDescription = chipDescription(day, lang)
                        selected = day.isToday
                    }
                    .testTag("day_${day.date}")
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text("${day.day}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(fg))
                Text(day.weekday, style = MaterialTheme.typography.labelMedium, color = Color(fg), maxLines = 1)
                Canvas(Modifier.size(10.dp)) {
                    val r = size.minDimension / 2
                    if (hollow) {
                        drawCircle(
                            dot, radius = r - 1.dp.toPx(), style = Stroke(
                                width = 1.5.dp.toPx(),
                                pathEffect = if (day.dot == DayDot.FUTURE) PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx())) else null
                            )
                        )
                    } else drawCircle(dot, radius = r)
                }
            }
        }
    }
}

/** Big number with a small unit: "+12,5 h". */
@Composable
private fun BigValue(value: String, unit: String, color: Color = Color.Unspecified, modifier: Modifier = Modifier) {
    Text(
        buildAnnotatedString {
            append(value)
            withStyle(SpanStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold)) { append(" $unit") }
        },
        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = color, maxLines = 1,
        modifier = modifier
    )
}

/** Sparkline of the flextime trend: line, light area below, a dot on today's value. */
@Composable
internal fun Sparkline(values: List<Double>, lang: String, modifier: Modifier = Modifier) {
    val points = remember(values) { sparklinePoints(values) }
    if (points.isEmpty()) return
    val line = MaterialTheme.colorScheme.primary
    val description = sparkDescription(values, lang)
    key(description) {
    Canvas(modifier.semantics { contentDescription = description }.testTag("flex_sparkline")) {
        val pad = 4.dp.toPx()
        val w = size.width - 2 * pad
        val h = size.height - 2 * pad
        fun o(p: SparkPoint) = Offset(pad + p.x * w, pad + p.y * h)
        val path = Path().apply {
            points.forEachIndexed { i, p -> if (i == 0) moveTo(o(p).x, o(p).y) else lineTo(o(p).x, o(p).y) }
        }
        if (points.size > 1) {
            val area = Path().apply {
                addPath(path)
                lineTo(o(points.last()).x, size.height)
                lineTo(o(points.first()).x, size.height)
                close()
            }
            drawPath(area, line.copy(alpha = 0.12f))
            drawPath(path, line, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        }
        drawCircle(line, radius = 3.5.dp.toPx(), center = o(points.last()))
    }
    }
}

/** Tile "Gleitzeit heute": today's balance, the trend as a sparkline and the traffic light. */
@Composable
internal fun FlexTile(monitor: FlexMonitorResult?, trend: List<Double>, lang: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Tile(modifier.testTag("tile_flex"), onClick) {
        Text(t("fmon_today", lang), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (monitor == null) {
            BigValue("–", "h")
            Text(t("flex_no_statement", lang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Tile
        }
        BigValue(signedShort(monitor.current, lang), "h", modifier = Modifier.testTag("tile_flex_value"))
        Sparkline(trend, lang, Modifier.fillMaxWidth().height(52.dp).padding(vertical = 4.dp))
        val (bg, fg) = flexStatusColors(monitor.status)
        LightPill(flexLightText(monitor.status, lang), bg, fg, flexDotColor(monitor.status), Modifier.padding(top = 4.dp))
    }
}

/** The quota ring: arc for the actual quota, a mark at the configured quota, the percentage in the middle. */
@Composable
internal fun QuotaRing(data: MonthData, lang: String, modifier: Modifier = Modifier) {
    val level = quotaLevel(data)
    val (_, _, arcColor) = levelColors(level)
    val track = MaterialTheme.colorScheme.outlineVariant
    val mark = MaterialTheme.colorScheme.onSurface
    val fraction = ringFraction(data.tatsaechlicheRemoteQuote)
    val markAt = ringFraction(data.individuelleQuote)
    val description = ringDescription(data, lang)
    key(description) {   // see WeekStrip: a new node so that the spoken text follows the figures
    Box(modifier.semantics { contentDescription = description }.testTag("quota_ring"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = 9.dp.toPx()
            val d = size.minDimension - stroke
            val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
            drawArc(track, 0f, 360f, false, topLeft, Size(d, d), style = Stroke(stroke))
            if (fraction > 0f) drawArc(arcColor, -90f, 360f * fraction, false, topLeft, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Round))
            // the mark of the quota: a short line across the ring
            val angle = Math.toRadians((360.0 * markAt) - 90.0)
            val c = Offset(size.width / 2, size.height / 2)
            val rIn = d / 2 - stroke
            val rOut = d / 2 + stroke * 0.8f
            drawLine(
                mark,
                Offset(c.x + (rIn * Math.cos(angle)).toFloat(), c.y + (rIn * Math.sin(angle)).toFloat()),
                Offset(c.x + (rOut * Math.cos(angle)).toFloat(), c.y + (rOut * Math.sin(angle)).toFloat()),
                strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round
            )
        }
        Text(
            "${Math.round(data.tatsaechlicheRemoteQuote)} %", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
    }
}

/** Tile "Remote-Quote": ring, the configured maximum and the traffic light. */
@Composable
internal fun QuotaTile(data: MonthData, lang: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val level = quotaLevel(data)
    val (bg, fg, dot) = levelColors(level)
    Tile(modifier.testTag("tile_quota"), onClick) {
        Text(t("remote_quote", lang), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuotaRing(data, lang, Modifier.size(76.dp))
            Column(Modifier.weight(1f)) {
                Text(t("quota_target", lang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${numText(data.individuelleQuote, lang)} %", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        LightPill(quotaLightText(level, lang), bg, fg, dot)
    }
}

/** Ist / Remote / Spielraum. */
@Composable
internal fun DashboardStats(data: MonthData, lang: String, stacked: Boolean) {
    val items = listOf(
        t("stat_ist", lang) to "${numText(data.istArbeitszeitLaufend, lang)} h",
        t("remote_count", lang) to "${numText(data.istRemoteStundenLaufend, lang)} h",
        t("stat_room", lang) to "${numText(remainingRemoteHours(data).coerceAtLeast(0.0), lang)} h"
    )
    if (stacked) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { (label, value) -> StatCard(label, value, Modifier.fillMaxWidth(), horizontal = true) }
        }
    } else {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { (label, value) ->
                Tile(Modifier.weight(1f).fillMaxHeight()) {
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Section heading with an optional "Alle" link on the right. */
@Composable
internal fun SectionHeader(title: String, lang: String, onAll: (() -> Unit)?, allDescription: String) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        if (onAll != null) {
            TextButton(onClick = onAll, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = allDescription }) {
                Text(t("show_all", lang), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** An open finding of the statement check with the "Geprüft" action. */
@Composable
internal fun OpenPointCard(f: CheckFinding, lang: String, onAck: (CheckFinding, Boolean) -> Unit) {
    val red = f.level == CheckLevel.RED
    val s = MaterialTheme.status
    val scheme = MaterialTheme.colorScheme
    val accent = if (red) scheme.error else s.warning
    val bg = if (red) s.errRow else s.warnRow
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg)
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)
            .testTag("open_${f.date}_${f.code}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(if (red) Icons.Default.Warning else Icons.Default.Info, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(dayLabel(f.date, lang), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = scheme.onSurface)
            Text(f.text(lang), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(
            onClick = { onAck(f, true) },
            modifier = Modifier.heightIn(min = 48.dp).semantics {
                contentDescription = t("check_ack", lang) + ": " + dayLabel(f.date, lang) + ", " + f.text(lang)
                stateDescription = t("switch_off", lang)
            },
            contentPadding = PaddingValues(horizontal = 12.dp)
        ) {
            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(t("check_ack", lang), color = scheme.onSurface)
        }
    }
}

/** A row of "Letzte Einträge": location icon, day and location, times with the IZ of the day, net hours. */
@Composable
internal fun RecentEntryRow(entry: WorkEntry, lang: String, dayEntries: List<WorkEntry> = listOf(entry), onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val location = WorkLocations.of(entry)
    val office = location == WorkLocations.OFFICE
    val label = when (location) {
        WorkLocations.OFFICE -> t("badge_office", lang)
        WorkLocations.MIXED -> t("badge_mixed", lang)
        else -> t("remote_count", lang)
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = t("edit_entry_for", lang).format(entry.datum) }
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag("recent_${entry.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                .background(if (office) scheme.surfaceVariant else scheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (office) AppIcons.Business else Icons.Default.Home, contentDescription = null,
                tint = if (office) scheme.onSurfaceVariant else scheme.onPrimaryContainer
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                "${dayLabel(entry.datum, lang)} · $label", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            // times, IZ mark (tap copies) and exact duration; a mixed day shows its split in its own small line
            EntryTimeLine(entry, dayEntries, lang, dash = "–", muted = true)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${exactHoursText(TimeExact.entryNetSeconds(entry), lang)} h", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (location == WorkLocations.MIXED) {
                Text(
                    "${t("remote_count", lang)} ${exactHoursText(TimeExact.entryRemoteSeconds(entry), lang)} h",
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant
                )
            }
        }
    }
}
