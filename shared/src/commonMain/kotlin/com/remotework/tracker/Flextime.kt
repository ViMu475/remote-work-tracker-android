package com.remotework.tracker

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * Flextime (Gleitzeit) per month: the data behind the trend chart, the month analysis, the proposals to
 * reduce overtime and the flextime lines of the final report. Same rules as flask-tracker
 * (`services/flex_service.py`, `services/flex_analysis.py`).
 *
 * Every statement carries three numbers (hours): the balance at the start of the month ([FlexEntry.vorperiode]),
 * the change during the month ([FlexEntry.aktuell]) and the balance at the end of the month ([FlexEntry.gesamt]).
 * They are kept in [TrackerState.gleitzeitVerlauf], one entry per month.
 *
 * Limits (hours): at the end of a month the balance must not be above 40 hours ([Flextime.LIMIT]); above that it is
 * red and the team leader or head of department has to be informed. From 35 hours on it is yellow (close to the
 * limit). Hours above 60 are cut off at the end of the month. Below zero: below -40 hours yellow, below -60 hours red.
 */
@Serializable
data class FlexEntry(
    val jahr: Int,
    val monat: Int,
    val vorperiode: Double? = null,
    val aktuell: Double? = null,
    val gesamt: Double? = null
)

enum class FlexStatus { OK, YELLOW_POS, RED_POS, YELLOW_NEG, RED_NEG }

enum class DayFlag { NO_ENTRY, LONG_DAY, EARLY, LATE, NON_WORKING_DAY }

enum class Priority { HIGH, MEDIUM, INFO }

enum class AdviceCode {
    CAP_CUT, REDUCE, NEAR_LIMIT, FLEX_DAYS, SHORTER_DAYS, APPROVAL, TREND_UP, TREND_UP_OVER,
    LONG_DAYS, DAILY_SURPLUS, WEEKEND_WORK, OUTSIDE_WINDOW, BUILD_UP, CHECK_MISSING, ON_TRACK
}

/** Year and month (1-12) of a point of the series. */
data class MonthRef(val year: Int, val month: Int)

data class FlexSummary(
    val latest: Double?, val latestMonth: MonthRef?,
    val min: Double?, val minMonth: MonthRef?,
    val max: Double?, val maxMonth: MonthRef?,
    val status: FlexStatus?, val monthsYellow: Int, val monthsRed: Int
)

data class DayRow(
    val datum: String, val weekday: Int, val entries: Int, val start: String?, val end: String?,
    val net: Double, val remote: Double, val soll: Double, val delta: Double, val balance: Double,
    val flags: List<DayFlag>
)

data class WeekRow(val year: Int, val week: Int, val days: Int, val net: Double, val soll: Double, val delta: Double)

data class LongestDay(val datum: String, val net: Double)

data class MonthTotals(
    val daysWorked: Int, val net: Double, val remote: Double, val soll: Double, val deltaCalc: Double,
    val avgNet: Double?, val avgStart: String?, val avgEnd: String?, val longest: LongestDay?,
    val longDays: Int, val earlyDays: Int, val lateDays: Int, val nonWorkingDays: Int,
    val missingDays: List<String>, val missingHours: Double,
    /** The exact sums in seconds (the hour values above are rounded for display). */
    val netSeconds: Long = 0, val remoteSeconds: Long = 0, val sollSeconds: Long = 0, val deltaSeconds: Long = 0,
    val avgNetSeconds: Long? = null
)

data class MonthAnalysis(
    val year: Int, val month: Int, val complete: Boolean, val hasEntries: Boolean,
    val days: List<DayRow>, val weeks: List<WeekRow>, val totals: MonthTotals,
    val flex: FlexEntry?, val flexStatus: FlexStatus?,
    /** Change of the statement minus "net minus target" of the daily entries; null when it cannot be compared. */
    val difference: Double?
)

/** One proposal. The numbers it needs are in [values] (keys depend on the code), [until] is an ISO date. */
data class AdviceItem(val code: AdviceCode, val priority: Priority, val values: Map<String, Double> = emptyMap(), val until: String? = null)

data class Advice(val asOf: MonthRef?, val balance: Double?, val status: FlexStatus?, val trend: Double?, val items: List<AdviceItem>)

object Flextime {
    const val LIMIT = 40.0                  // the balance must not be above this at the end of a month (red above)
    const val WARN_FROM = 35.0              // yellow from here on (close to the limit)
    const val CAP_LIMIT = 60.0              // hours above this are cut off at the end of the month
    const val NEG_YELLOW = 40.0             // below -40 h yellow
    const val NEG_RED = 60.0                // below -60 h red
    const val TARGET_BUFFER = 30.0          // comfortable level below the limit, the goal of the proposals
    const val LONG_DAY_HOURS = 10.0
    private const val MAX_ABS_HOURS = 10000.0
    private const val CENTI_HOUR_SECONDS = 36L  // 0.01 h, the resolution of a statement
    private const val EARLIEST_START = 6 * 60   // work before 06:00 does not count
    private const val LATEST_END = 20 * 60      // work after 20:00 does not count
    private const val MIN_HORIZON_WORKDAYS = 5  // fewer working days left in the month: plan until the end of the next month
    private const val TREND_MONTHS = 3
    private const val MIN_TREND_PER_MONTH = 0.5
    private const val MAX_TREND_WARNING_MONTHS = 6.0
    private const val DAILY_SURPLUS_FROM = 0.3

    /** Hours rounded to two decimals for display (via whole seconds); never add these up. */
    private fun r2(v: Double) = TimeExact.round2(v)
    private fun r2(seconds: Long) = TimeExact.round2(seconds)

    /** [balance] above [threshold] at statement resolution (two decimals). */
    private fun above(balance: Double, threshold: Double) = TimeExact.centiAbove(balance, threshold)

    /**
     * Traffic light of a balance: red above 40 h, yellow above 35 h, yellow below -40 h, red below -60 h; null without a
     * number. Decided on two decimals like the statement ([TimeExact.centiAbove]): 40 h + 12 s shows 40.00 and is not red.
     */
    fun status(balance: Double?): FlexStatus? {
        if (balance == null || balance.isNaN()) return null
        return when {
            above(balance, LIMIT) -> FlexStatus.RED_POS
            above(balance, WARN_FROM) -> FlexStatus.YELLOW_POS
            TimeExact.centiBelow(balance, -NEG_RED) -> FlexStatus.RED_NEG
            TimeExact.centiBelow(balance, -NEG_YELLOW) -> FlexStatus.YELLOW_NEG
            else -> FlexStatus.OK
        }
    }

    private fun hours(v: Double?): Double? = v?.takeIf { it.isFinite() && abs(it) < MAX_ABS_HOURS }?.let { TimeExact.round2Decimal(it) }

    /** A valid entry or null (month outside 1-12, year outside 1900-2200, no usable number). */
    fun cleanEntry(e: FlexEntry): FlexEntry? {
        if (e.monat !in 1..12 || e.jahr !in 1900..2200) return null
        val clean = e.copy(vorperiode = hours(e.vorperiode), aktuell = hours(e.aktuell), gesamt = hours(e.gesamt))
        return clean.takeIf { it.vorperiode != null || it.aktuell != null || it.gesamt != null }
    }

    /** Valid entries only, one per month (the last wins), sorted by year and month. */
    fun normalize(entries: List<FlexEntry>): List<FlexEntry> {
        val unique = LinkedHashMap<Pair<Int, Int>, FlexEntry>()
        for (e in entries) cleanEntry(e)?.let { unique[it.jahr to it.monat] = it }
        return unique.values.sortedWith(compareBy({ it.jahr }, { it.monat }))
    }

    /** Stores the numbers of one statement; the state stays unchanged without a month or a usable number. */
    fun record(state: TrackerState, balance: FlexBalance?, year: Int? = balance?.year, month: Int? = balance?.month): TrackerState {
        if (balance == null || year == null || month == null) return state
        val entry = cleanEntry(FlexEntry(year, month, balance.previous, balance.current, balance.total)) ?: return state
        val rest = normalize(state.gleitzeitVerlauf).filter { it.jahr != year || it.monat != month }
        return state.copy(gleitzeitVerlauf = normalize(rest + entry))
    }

    /** The series for charts and reports. Older data that only has the latest balance is included as one point. */
    fun series(state: TrackerState): List<FlexEntry> {
        val entries = normalize(state.gleitzeitVerlauf)
        val saldo = state.gleitzeitSaldo ?: return entries
        val y = saldo.year
        val m = saldo.month
        if (y == null || m == null) return entries
        val entry = cleanEntry(FlexEntry(y, m, saldo.previous, saldo.current, saldo.total)) ?: return entries
        return if (entries.any { it.jahr == y && it.monat == m }) entries else normalize(entries + entry)
    }

    fun summarize(entries: List<FlexEntry>): FlexSummary {
        val totals = entries.filter { it.gesamt != null }
        if (totals.isEmpty()) return FlexSummary(null, null, null, null, null, null, null, 0, 0)
        fun ref(e: FlexEntry) = MonthRef(e.jahr, e.monat)
        val low = totals.minByOrNull { it.gesamt!! }!!
        val high = totals.maxByOrNull { it.gesamt!! }!!
        val states = totals.map { status(it.gesamt) }
        return FlexSummary(
            latest = totals.last().gesamt, latestMonth = ref(totals.last()),
            min = low.gesamt, minMonth = ref(low), max = high.gesamt, maxMonth = ref(high),
            status = states.last(),
            monthsYellow = states.count { it == FlexStatus.YELLOW_POS || it == FlexStatus.YELLOW_NEG },
            monthsRed = states.count { it == FlexStatus.RED_POS || it == FlexStatus.RED_NEG }
        )
    }

    // ---- month analysis ----

    private fun lastDayOf(year: Int, month: Int): LocalDate =
        LocalDate(year, month, 1).plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)

    /** Target hours of a calendar day: 0 on weekends and holidays, the special days of December are shortened. */
    fun targetHours(day: LocalDate, perDay: Double): Double = TimeExact.hours(targetSeconds(day, TimeExact.seconds(perDay)))

    /** Target seconds of a calendar day (see [targetHours]). */
    fun targetSeconds(day: LocalDate, perDaySeconds: Long): Long {
        if (day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY || BavarianHolidays.isHoliday(day.toString())) return 0L
        return TrackerCalculations.targetSecondsOfDay(day.monthNumber, day.dayOfMonth, perDaySeconds)
    }

    /** Working days (with target hours) from [start] to [end], both included. */
    fun workdays(start: LocalDate, end: LocalDate, perDay: Double = 8.0): List<LocalDate> {
        val days = ArrayList<LocalDate>()
        var day = start
        while (day <= end) {
            if (targetHours(day, perDay) > 0) days.add(day)
            day = day.plus(1, DateTimeUnit.DAY)
        }
        return days
    }

    private fun isoWeek(day: LocalDate): Pair<Int, Int> {
        val thursday = day.plus(4 - day.dayOfWeek.isoDayNumber, DateTimeUnit.DAY)
        return thursday.year to (thursday.dayOfYear - 1) / 7 + 1
    }

    /** Seconds since midnight of an entry time "H:MM", "HH:MM" or "HH:MM:SS" (release 1.3.2), or null. */
    private fun secondsOf(text: String?): Long? = TimeExact.clockSeconds(text)

    private fun clockOf(minutes: Long): String =
        "${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"

    private fun num(v: Double) = if (v.isFinite()) v else 0.0

    /** The detailed analysis of one month from the daily entries (see the file comment). */
    fun analyzeMonth(state: TrackerState, year: Int, month: Int, today: LocalDate = TrackerCalculations.getCurrentDate()): MonthAnalysis {
        val perDay = state.sollStundenProTag.takeIf { it.isFinite() && it > 0 } ?: 8.0
        val first = LocalDate(year, month, 1)
        val last = lastDayOf(year, month)
        val through: LocalDate? = if (today >= last) last else if (today >= first) today else null  // target hours count until here

        val entriesByDay = HashMap<LocalDate, List<WorkEntry>>()
        val prefix = "$year-${month.toString().padStart(2, '0')}-"
        for ((key, list) in state.dailyRecords) {
            if (!key.startsWith(prefix) || list.isEmpty()) continue
            val day = try { LocalDate.parse(key) } catch (e: Exception) { continue }
            entriesByDay[day] = list
        }
        val days = (entriesByDay.keys + (if (through != null) workdays(first, through, perDay) else emptyList())).toSortedSet()

        // Each day is taken at statement resolution: the time system credits a day with two decimals, so the exact
        // net (and remote) seconds of a day are rounded to 0.01 h (36 s, halves away from zero) and everything else
        // (weeks, month totals, delta, average, difference to the statement) is the exact sum of those day values.
        // Same rule as the desktop app. Only this analysis does that; all other totals stay exact to the second.
        val perDaySeconds = TimeExact.seconds(perDay)
        val rows = ArrayList<DayRow>()
        val rowSeconds = ArrayList<LongArray>()                          // net, remote, soll of each row
        var balance = 0L
        for (day in days) {
            val mine = entriesByDay[day] ?: emptyList()
            val exactNet = mine.sumOf { TimeExact.entryNetSeconds(it) }
            val net = TimeExact.centiHours(exactNet) * CENTI_HOUR_SECONDS
            val remote = TimeExact.centiHours(mine.sumOf { TimeExact.entryRemoteSeconds(it) }) * CENTI_HOUR_SECONDS
            val starts = mine.mapNotNull { secondsOf(it.startTime) }
            val ends = mine.mapNotNull { secondsOf(it.endTime) }
            val soll = if (through != null && day <= through) targetSeconds(day, perDaySeconds) else 0L
            balance += net - soll
            val flags = ArrayList<DayFlag>()
            if (mine.isEmpty()) flags.add(DayFlag.NO_ENTRY)
            if (exactNet > TimeExact.seconds(LONG_DAY_HOURS)) flags.add(DayFlag.LONG_DAY)
            if (starts.isNotEmpty() && starts.min() < EARLIEST_START * TimeExact.SECONDS_PER_MINUTE) flags.add(DayFlag.EARLY)
            if (ends.isNotEmpty() && ends.max() > LATEST_END * TimeExact.SECONDS_PER_MINUTE) flags.add(DayFlag.LATE)
            if (mine.isNotEmpty() && targetSeconds(day, perDaySeconds) == 0L) flags.add(DayFlag.NON_WORKING_DAY)
            rows.add(
                DayRow(
                    datum = day.toString(), weekday = day.dayOfWeek.isoDayNumber, entries = mine.size,
                    start = starts.minOrNull()?.let { IndustrialTime.clockText(it) }, end = ends.maxOrNull()?.let { IndustrialTime.clockText(it) },
                    net = r2(net), remote = r2(remote), soll = r2(soll), delta = r2(net - soll), balance = r2(balance), flags = flags
                )
            )
            rowSeconds.add(longArrayOf(net, remote, soll))
        }

        val weeks = LinkedHashMap<Pair<Int, Int>, LongArray>()       // net, soll, days worked
        for ((i, row) in rows.withIndex()) {
            val week = weeks.getOrPut(isoWeek(LocalDate.parse(row.datum))) { LongArray(3) }
            week[0] += rowSeconds[i][0]
            week[1] += rowSeconds[i][2]
            if (rowSeconds[i][0] > 0) week[2] = week[2] + 1
        }
        val weekRows = weeks.entries.sortedWith(compareBy({ it.key.first }, { it.key.second })).map { (key, v) ->
            WeekRow(key.first, key.second, v[2].toInt(), r2(v[0]), r2(v[1]), r2(v[0] - v[1]))
        }

        val workedIdx = rows.indices.filter { rowSeconds[it][0] > 0 }
        val worked = workedIdx.map { rows[it] }
        val netTotal = rowSeconds.sumOf { it[0] }
        val remoteTotal = rowSeconds.sumOf { it[1] }
        val sollTotal = rowSeconds.sumOf { it[2] }
        val startSeconds = worked.mapNotNull { secondsOf(it.start) }
        val endSeconds = worked.mapNotNull { secondsOf(it.end) }
        val longestIdx = workedIdx.maxByOrNull { rowSeconds[it][0] }
        val deltaSeconds = netTotal - sollTotal
        val avgNetSeconds = if (workedIdx.isNotEmpty()) TimeExact.floorDiv(netTotal + workedIdx.size / 2, workedIdx.size.toLong()) else null
        val missing = rows.indices.filter { DayFlag.NO_ENTRY in rows[it].flags }
        val flex = series(state).firstOrNull { it.jahr == year && it.monat == month }
        val monthOver = through == last

        return MonthAnalysis(
            year = year, month = month, complete = monthOver, hasEntries = entriesByDay.isNotEmpty(),
            days = rows, weeks = weekRows,
            totals = MonthTotals(
                daysWorked = worked.size, net = r2(netTotal), remote = r2(remoteTotal), soll = r2(sollTotal), deltaCalc = r2(deltaSeconds),
                avgNet = if (workedIdx.isNotEmpty()) TimeExact.ratioHours(netTotal, workedIdx.size.toLong()) else null,  // mean of the day values, rounded once
                // mean to the whole minute, cut off (the same value as the mean of whole minutes for times without seconds)
                avgStart = if (startSeconds.isNotEmpty()) clockOf(TimeExact.floorDiv(startSeconds.sum(), startSeconds.size * 60L)) else null,
                avgEnd = if (endSeconds.isNotEmpty()) clockOf(TimeExact.floorDiv(endSeconds.sum(), endSeconds.size * 60L)) else null,
                longest = longestIdx?.let { LongestDay(rows[it].datum, rows[it].net) },
                longDays = rows.count { DayFlag.LONG_DAY in it.flags }, earlyDays = rows.count { DayFlag.EARLY in it.flags },
                lateDays = rows.count { DayFlag.LATE in it.flags }, nonWorkingDays = rows.count { DayFlag.NON_WORKING_DAY in it.flags },
                missingDays = missing.map { rows[it].datum }, missingHours = r2(missing.sumOf { rowSeconds[it][2] }),
                netSeconds = netTotal, remoteSeconds = remoteTotal, sollSeconds = sollTotal, deltaSeconds = deltaSeconds,
                avgNetSeconds = avgNetSeconds
            ),
            flex = flex, flexStatus = status(flex?.gesamt),
            // the statement's change (two decimals) against the delta of the day values (also two decimals per day)
            difference = if (flex?.aktuell != null && monthOver && entriesByDay.isNotEmpty())
                r2(TimeExact.statementSeconds(flex.aktuell) - deltaSeconds) else null
        )
    }

    // ---- proposals ----

    private fun priorityOrder(p: Priority) = when (p) { Priority.HIGH -> 0; Priority.MEDIUM -> 1; Priority.INFO -> 2 }

    /**
     * Proposals from the latest month-end balance: what to do to get below the buffer (flextime days or shorter
     * days), when the supervisor has to be informed (above 40 h), what the trend means and which habits of the last month cause the overtime.
     * Nothing is changed by this. [analysis] is [analyzeMonth] of the latest month (optional).
     */
    fun advice(state: TrackerState, today: LocalDate = TrackerCalculations.getCurrentDate(),
               entries: List<FlexEntry> = series(state), analysis: MonthAnalysis? = null): Advice {
        val usable = entries.filter { it.gesamt != null }
        if (usable.isEmpty()) return Advice(null, null, null, null, emptyList())
        val latest = usable.last()
        val balance = latest.gesamt!!
        val now = status(balance)
        val perDay = state.sollStundenProTag.takeIf { it.isFinite() && it > 0 } ?: 8.0
        val changes = usable.takeLast(TREND_MONTHS).mapNotNull { it.aktuell }
        val changeSeconds = changes.sumOf { TimeExact.statementSeconds(it) }
        // the trend in hours per month, rounded once on the exact average
        val trend = if (changes.isEmpty()) null else TimeExact.ratioHours(changeSeconds, changes.size.toLong())

        val endOfMonth = lastDayOf(today.year, today.monthNumber)
        var plan = workdays(today, endOfMonth, perDay)
        if (plan.size < MIN_HORIZON_WORKDAYS) {
            val following = endOfMonth.plus(1, DateTimeUnit.DAY)
            plan = workdays(today, lastDayOf(following.year, following.monthNumber), perDay)
        }

        val items = ArrayList<AdviceItem>()
        fun add(code: AdviceCode, priority: Priority, until: String? = null, vararg values: Pair<String, Double>) {
            items.add(AdviceItem(code, priority, values.toMap(), until))
        }

        // thresholds decided on two decimals like the statement (the balance of a statement has two decimals anyway)
        val overLimit = above(balance, LIMIT)
        if (above(balance, CAP_LIMIT)) add(AdviceCode.CAP_CUT, Priority.HIGH, null, "over" to r2(balance - CAP_LIMIT), "limit" to CAP_LIMIT)
        if (above(balance, TARGET_BUFFER)) {
            val need = r2(balance - TARGET_BUFFER)
            val priority = if (overLimit) Priority.HIGH else Priority.MEDIUM
            if (overLimit) {
                add(AdviceCode.REDUCE, priority, null, "balance" to balance, "over" to r2(balance - LIMIT),
                    "limit" to LIMIT, "target" to TARGET_BUFFER, "need" to need)
            } else {
                add(AdviceCode.NEAR_LIMIT, priority, null, "balance" to balance, "toLimit" to r2(LIMIT - balance),
                    "limit" to LIMIT, "target" to TARGET_BUFFER, "need" to need)
            }
            val needSeconds = TimeExact.seconds(need)
            val perDaySeconds = TimeExact.seconds(perDay)
            val full = TimeExact.floorDiv(needSeconds, perDaySeconds)
            add(AdviceCode.FLEX_DAYS, priority, null, "days" to TimeExact.ratioRounded(needSeconds, perDaySeconds, 1), "fullDays" to full.toDouble(),
                "rest" to r2(needSeconds - full * perDaySeconds), "soll" to perDay)
            if (plan.isNotEmpty()) add(AdviceCode.SHORTER_DAYS, priority, plan.last().toString(),
                "perDay" to TimeExact.ratioHours(needSeconds, plan.size.toLong()), "workdays" to plan.size.toDouble())
            if (overLimit) add(AdviceCode.APPROVAL, Priority.HIGH, null, "limit" to LIMIT)
            if (trend != null && trend > MIN_TREND_PER_MONTH) add(AdviceCode.TREND_UP_OVER, Priority.MEDIUM, null, "trend" to trend)
        } else if (trend != null && trend > MIN_TREND_PER_MONTH) {
            // months = (limit - balance) / exact trend = (limit - balance) * n / sum of the changes (all in seconds)
            val monthsNum = (TimeExact.seconds(LIMIT) - TimeExact.statementSeconds(balance)) * changes.size
            if (monthsNum <= MAX_TREND_WARNING_MONTHS.toLong() * changeSeconds) add(AdviceCode.TREND_UP, Priority.MEDIUM, null,
                "trend" to trend, "months" to TimeExact.ratioRounded(monthsNum, changeSeconds, 1), "limit" to LIMIT)
        }

        if (above(balance, 10.0) && analysis != null) {
            val t = analysis.totals
            if (t.longDays > 0) add(AdviceCode.LONG_DAYS, Priority.MEDIUM, null, "n" to t.longDays.toDouble(), "limit" to LONG_DAY_HOURS)
            val perDaySeconds = TimeExact.seconds(perDay)
            // the surplus per day as an exact ratio: (net total - days * target) / days; older callers without
            // seconds: the shown average (one day)
            val exact = t.avgNetSeconds != null && t.daysWorked > 0
            val surplusNum = if (exact) t.netSeconds - perDaySeconds * t.daysWorked
                else (t.avgNet?.let { TimeExact.seconds(it) } ?: perDaySeconds) - perDaySeconds
            val surplusDen = if (exact) t.daysWorked.toLong() else 1L
            if (surplusNum > TimeExact.seconds(DAILY_SURPLUS_FROM) * surplusDen) add(AdviceCode.DAILY_SURPLUS, Priority.MEDIUM, null,
                "avgOver" to TimeExact.ratioHours(surplusNum, surplusDen),
                "perMonth" to TimeExact.ratioHours(surplusNum * t.daysWorked, surplusDen, 1), "soll" to perDay)
            if (t.nonWorkingDays > 0) add(AdviceCode.WEEKEND_WORK, Priority.MEDIUM, null, "n" to t.nonWorkingDays.toDouble())
            if (t.earlyDays + t.lateDays > 0) add(AdviceCode.OUTSIDE_WINDOW, Priority.INFO, null, "n" to (t.earlyDays + t.lateDays).toDouble())
        }

        if (now == FlexStatus.YELLOW_NEG || now == FlexStatus.RED_NEG) {
            add(AdviceCode.CHECK_MISSING, Priority.HIGH, null, "balance" to balance)
        } else if (TimeExact.centiBelow(balance, -10.0)) {
            add(AdviceCode.BUILD_UP, Priority.INFO, null, "balance" to balance, "need" to r2(-balance))
        }
        if (items.isEmpty()) add(AdviceCode.ON_TRACK, Priority.INFO, null, "balance" to balance)

        return Advice(
            asOf = MonthRef(latest.jahr, latest.monat), balance = balance, status = now, trend = trend,
            items = items.sortedBy { priorityOrder(it.priority) }
        )
    }
}
