package com.remotework.tracker

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.math.abs

/**
 * Daily flextime monitor: the balance today and a plan for the open days of the month. Same rules as the desktop
 * app (`services/flex_monitor.py`).
 *
 * Rule: at the end of a month the balance must not be above 40 hours ([Flextime.LIMIT]). Above that it is red, and as
 * soon as the balance really is above 40 hours the supervisor (team leader or head of department) has to be informed.
 *
 * Balance today ([FlexMonitorResult.current]):
 *     the total of the latest statement (as of its key date, the last day the time system evaluated)
 *   + what closed months carried ([FlexBalance.carried], see [foldMonth])
 *   + for every day after the key date that has entries: credited net hours - target hours of the day
 *   + for every day of the statement month up to the key date whose entries were made or changed by hand:
 *     credited net hours - the hours the statement credited that day (e.g. a missing clock-out the system closed itself)
 *   - target hours of every flextime day (marked as free) after the key date and before today.
 * The time system credits at most 10 hours a day. Working days after the key date and before today without an entry
 * are not counted (not recorded yet); they are listed so they can be entered.
 *
 * The plan: the balance at the end of the month if every open working day (no entry yet, not marked as free) is
 * worked exactly at its target, minus the flextime days planned from today on. What is left up to the limit is
 * spread over the open days; for the usual start time (median of the last worked days) the latest time to leave is
 * shown (the break the time system deducts is included). There is no forecast from past working habits.
 *
 * Nothing in [compute] changes the state.
 */
object FlexMonitor {
    const val FLEX_DAY = "flex_day"           // flextime day: costs the target hours
    const val LEAVE = "leave"                 // leave: neutral
    val FREE_KINDS = listOf(FLEX_DAY, LEAVE)
    const val MAX_DAY_HOURS = 10.0            // never plan more than 10 h net on a day
    const val MAX_CREDIT_HOURS = 10.0         // the time system credits at most 10 h a day (statutory maximum)
    const val OLD_STATEMENT_DAYS = 31         // a key date older than this: ask for a current statement
    private const val LATEST_END = 20 * 60    // work after 20:00 does not count
    private const val AVERAGE_DAYS = 10       // the usual start: median of the last 10 worked days
    const val DEFAULT_START = "08:00"

    /** Hours rounded to two decimals for display only (all sums are kept in whole seconds). */
    private fun r2(seconds: Long) = TimeExact.round2(seconds)

    private fun sec(hours: Double) = TimeExact.seconds(hours)
    private val maxDaySeconds = TimeExact.seconds(MAX_DAY_HOURS)
    private val maxCreditSeconds = TimeExact.seconds(MAX_CREDIT_HOURS)

    internal fun iso(value: String?): LocalDate? {
        if (value == null || value.length != 10) return null
        return try { LocalDate.parse(value) } catch (e: Exception) { null }
    }

    private fun hours(v: Double?): Double? = v?.takeIf { it.isFinite() }

    /** Seconds since midnight of "H:MM", "HH:MM" or "HH:MM:SS" (release 1.3.2), or null. */
    private fun secondsOf(text: String?): Long? = TimeExact.clockSeconds(text)

    private fun lastDayOf(year: Int, month: Int): LocalDate =
        LocalDate(year, month, 1).plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)

    internal fun perDay(state: TrackerState): Double = state.sollStundenProTag.takeIf { it.isFinite() && it > 0 } ?: 8.0

    private fun entriesByDay(state: TrackerState): Map<LocalDate, List<WorkEntry>> {
        val out = HashMap<LocalDate, List<WorkEntry>>()
        for ((key, list) in state.dailyRecords) {
            val day = iso(key) ?: continue
            if (list.isNotEmpty()) out[day] = list
        }
        return out
    }

    /** Net seconds of the entries of a day, added up in whole seconds. */
    private fun net(entries: List<WorkEntry>): Long = entries.sumOf { TimeExact.entryNetSeconds(it) }

    /** Hours the time system credits for a day with [net] hours worked. */
    fun credit(net: Double): Double = minOf(net, MAX_CREDIT_HOURS)

    /** Seconds the time system credits for a day with [net] seconds worked. */
    fun creditSeconds(net: Long): Long = minOf(net, maxCreditSeconds)

    /** True when all entries of a day came unchanged from a statement (the statement already counts them). */
    fun isPlainImport(entries: List<WorkEntry>): Boolean = entries.all { it.source == SOURCE_PDF_IMPORT && !it.edited }

    /** The latest statement the balance starts from, or null without a usable balance. */
    internal data class Basis(
        val total: Long, val keyDate: LocalDate, val year: Int, val month: Int, val credited: Map<LocalDate, Long>,
        val carried: Long, val carriedUntil: LocalDate?, val countedUntil: LocalDate
    )

    internal fun basis(state: TrackerState): Basis? {
        val saldo = state.gleitzeitSaldo ?: return null
        val total = hours(saldo.total) ?: return null
        val year = saldo.year
        val month = saldo.month
        val validMonth = year != null && month != null && month in 1..12 && year in 1900..2200
        val key = iso(saldo.keyDate) ?: (if (validMonth) lastDayOf(year!!, month!!) else null) ?: return null  // older statements: the whole month
        val credited = HashMap<LocalDate, Long>()
        for ((day, h) in saldo.credited) {
            val d = iso(day) ?: continue
            credited[d] = TimeExact.statementSeconds(hours(h) ?: continue)        // two decimals: exact
        }
        val carriedUntil = iso(saldo.carriedUntil)
        return Basis(
            total = TimeExact.statementSeconds(total), keyDate = key, year = if (validMonth) year!! else key.year, month = if (validMonth) month!! else key.monthNumber,
            credited = credited, carried = sec(hours(saldo.carried) ?: 0.0), carriedUntil = carriedUntil,
            countedUntil = if (carriedUntil != null && carriedUntil > key) carriedUntil else key
        )
    }

    /**
     * True when a day's exact credit differs from what the statement credited by more than the precision of a
     * statement figure (two decimals = 18 s either way): 7 h 50 min against 7.83 h is the same day.
     */
    private fun differsFromStatement(credit: Long, credited: Long) = abs(credit - credited) > TimeExact.HALF_CENT_SECONDS

    /** What one day with entries adds to the balance in seconds: (delta, credited or null), or null when it adds nothing. */
    private fun dayDelta(base: Basis, day: LocalDate, entries: List<WorkEntry>, perDay: Long): Pair<Long, Long?>? {
        val credit = creditSeconds(net(entries))
        if (day > base.countedUntil) return (credit - Flextime.targetSeconds(day, perDay)) to null
        if (day.year == base.year && day.monthNumber == base.month && base.credited.isNotEmpty() &&
            (base.carriedUntil == null || day > base.carriedUntil) && !isPlainImport(entries)
        ) {
            val credited = base.credited[day] ?: 0L
            if (differsFromStatement(credit, credited)) return (credit - credited) to credited
        }
        return null
    }

    /** Days marked as flextime day or leave (damaged dates and unknown kinds are dropped). */
    fun freeDays(state: TrackerState): Map<LocalDate, String> {
        val out = HashMap<LocalDate, String>()
        for ((day, kind) in state.flexFreeDays) {
            val d = iso(day) ?: continue
            if (kind in FREE_KINDS) out[d] = kind
        }
        return out
    }

    /**
     * Latest time to leave ("HH:MM") when starting at [start] and working at most [netHours] net, with the break the
     * time system deducts; never after 20:00. Null without a valid start.
     */
    fun latestEnd(start: String, netHours: Double): String? = latestEndSeconds(start, sec(maxOf(0.0, netHours)))

    /**
     * [latestEnd] for at most [netSeconds] net. The allowed net minutes are floor((netSeconds + 18) / 60): 18 s is half
     * of 0.01 h, the resolution of a statement, so a max net shown as 9.00 h (e.g. 8.9981 h) allows 9 h and not 8 h 59 min
     * (same rule as the desktop app). The result is the last full minute whose net time does not exceed that.
     */
    fun latestEndSeconds(start: String, netSeconds: Long): String? {
        val begin = secondsOf(start) ?: return null
        val limitMinutes = TimeExact.floorDiv(maxOf(0L, netSeconds) + TimeExact.HALF_CENT_SECONDS, TimeExact.SECONDS_PER_MINUTE)
        var gross = 0
        for (minutes in 0..16 * 60) {                       // the net time never decreases with a longer day
            if (minutes - TrackerCalculations.statementBreakMinutes(minutes) > limitMinutes) break
            gross = minutes
        }
        // a start with seconds keeps them ("08:00:30" + 8 h 30 min = "16:30:30"); without seconds "HH:MM" as before
        return IndustrialTime.clockText(minOf(begin + gross * TimeExact.SECONDS_PER_MINUTE, LATEST_END * TimeExact.SECONDS_PER_MINUTE))
    }

    private fun usualStart(byDay: Map<LocalDate, List<WorkEntry>>, perDay: Double, before: LocalDate): String {
        val worked = byDay.entries.filter { (d, e) -> d < before && Flextime.targetHours(d, perDay) > 0 && net(e) > 0L }.sortedBy { it.key }
        val starts = worked.takeLast(AVERAGE_DAYS).mapNotNull { (_, entries) -> entries.mapNotNull { secondsOf(it.startTime) }.minOrNull() }.sorted()
        return if (starts.isNotEmpty()) IndustrialTime.clockText(starts[starts.size / 2]) else DEFAULT_START
    }

    /** The month before [today] when it ended above the limit (the "previous period" of this month's statement or its own point). */
    private fun previousMonthOver(state: TrackerState, today: LocalDate): PreviousOver? {
        val (prevYear, prevMonth) = if (today.monthNumber > 1) today.year to today.monthNumber - 1 else today.year - 1 to 12
        var end: Double? = null
        for (e in Flextime.series(state)) {
            if (e.jahr == today.year && e.monat == today.monthNumber && e.vorperiode != null) end = e.vorperiode
            else if (e.jahr == prevYear && e.monat == prevMonth && e.gesamt != null) end = end ?: e.gesamt
        }
        if (end == null || !TimeExact.centiAbove(end, Flextime.LIMIT)) return null
        return PreviousOver(prevYear, prevMonth, end)
    }

    /** The monitor for [today]; null without a statement balance ("no flextime balance yet"). */
    fun compute(state: TrackerState, today: LocalDate = TrackerCalculations.getCurrentDate()): FlexMonitorResult? {
        val base = basis(state) ?: return null
        val perDay = perDay(state)
        val perDaySec = sec(perDay)
        fun target(d: LocalDate) = Flextime.targetSeconds(d, perDaySec)
        val limit = Flextime.LIMIT
        val limitSec = sec(limit)
        val monthEnd = lastDayOf(today.year, today.monthNumber)
        val byDay = entriesByDay(state)
        val free = freeDays(state)
        val key = base.countedUntil           // days up to here are in the statement (or carried from a closed month)

        // 1. the balance today, in whole seconds
        var since = 0L
        var corrections = 0L
        val changes = ArrayList<FlexChange>()
        for ((day, entries) in byDay.entries.sortedBy { it.key }) {
            val (delta, credited) = dayDelta(base, day, entries, perDaySec) ?: continue
            if (credited == null) {
                since += delta
                changes.add(FlexChange(day.toString(), r2(net(entries)), r2(delta), r2(target(day)), null, FlexChangeKind.AFTER))
            } else {
                corrections += delta
                changes.add(FlexChange(day.toString(), r2(net(entries)), r2(delta), null, r2(credited), FlexChangeKind.CORRECTION))
            }
        }
        var takenFlex = 0L
        val unrecorded = ArrayList<String>()
        var day = key.plus(1, DateTimeUnit.DAY)
        while (day < today) {
            val soll = target(day)
            if (soll > 0 && day !in byDay) {
                if (free[day] == FLEX_DAY) takenFlex -= soll
                else if (day !in free) unrecorded.add(day.toString())
            }
            day = day.plus(1, DateTimeUnit.DAY)
        }
        val current = base.total + base.carried + since + corrections + takenFlex

        // 2. the rest of the month: open working days and the days marked as free (today included)
        val afterKey = key.plus(1, DateTimeUnit.DAY)
        val firstOpen = if (today > afterKey) today else afterKey
        val openDays = ArrayList<LocalDate>()
        val planned = ArrayList<PlannedFreeDay>()
        var plannedFlex = 0L
        if (firstOpen <= monthEnd) for (d in Flextime.workdays(firstOpen, monthEnd, perDay)) {
            if (d in byDay) continue
            val kind = free[d]
            if (kind != null) {
                planned.add(PlannedFreeDay(d.toString(), kind, r2(target(d))))
                if (kind == FLEX_DAY) plannedFlex -= target(d)
            } else openDays.add(d)
        }
        val endIfTarget = current + plannedFlex                  // balance at the end of the month, open days exactly at target
        val start = usualStart(byDay, perDay, today)

        // 3. the plan: what is left up to the limit, spread over the open days. As in the desktop app the share is the
        // exact ratio room / open days: every value is kept over the common denominator n (no second is lost, the
        // plan ends exactly at the limit) and rounded once for display; the latest time to leave uses whole minutes.
        val room = limitSec - endIfTarget
        val planDays = ArrayList<PlanDay>()
        val n = openDays.size.toLong()
        var endWithPlanN = endIfTarget * maxOf(1L, n)          // end of the month in seconds times n
        if (openDays.isNotEmpty()) {
            for (d in openDays) {
                val soll = target(d)
                val maxNetN = minOf(maxDaySeconds * n, maxOf(0L, soll * n + room))   // max net seconds times n
                endWithPlanN += maxNetN - soll * n
                planDays.add(PlanDay(d.toString(), d.dayOfWeek.isoDayNumber, r2(soll), TimeExact.ratioHours(maxNetN, n),
                    TimeExact.ratioHours(maxNetN - soll * n, n), start, latestEndSeconds(start, TimeExact.floorDiv(maxNetN, n))))
            }
        }
        val endWithPlanDen = maxOf(1L, n)
        // limit decisions at statement resolution (two decimals, as shown): 40 h + 12 s shows 40.00 and is not above
        val reachable = TimeExact.centiHoursOfRatio(endWithPlanN, endWithPlanDen) <= TimeExact.centiHours(limitSec)
        val flexDays = if (TimeExact.centiAbove(endIfTarget, limitSec)) {
            val need = endIfTarget - limitSec
            val targets = openDays.map { target(it) }.sortedDescending()
            var saved = 0L
            var used = 0
            var possible = false
            for (t in targets) {
                saved += t
                used += 1
                if (!TimeExact.centiAbove(endIfTarget - saved, limitSec)) {
                    possible = true
                    break
                }
            }
            if (possible) {
                FlexDaysAlternative(r2(need), used, true, r2(endIfTarget - saved))
            } else {
                val count = TimeExact.ceilDiv(need, perDaySec).toInt()
                FlexDaysAlternative(r2(need), count, false, r2(endIfTarget - count * perDaySec))
            }
        } else null

        // 4. hours above 60 are cut off at the end of the month; below -40 h (-60 h) the balance is yellow (red)
        val negYellow = -sec(Flextime.NEG_YELLOW)
        val capInfo = if (TimeExact.centiAbove(current, sec(Flextime.CAP_LIMIT))) CapInfo(r2(current - sec(Flextime.CAP_LIMIT))) else null
        val negative = if (TimeExact.centiBelow(endIfTarget, negYellow) || TimeExact.centiBelow(current, negYellow)) {
            val need = if (TimeExact.centiBelow(endIfTarget, negYellow)) negYellow - endIfTarget else 0L
            val roomUp = openDays.sumOf { maxCreditSeconds - target(it) }
            NegativeInfo(Flextime.status(TimeExact.hours(current)) ?: FlexStatus.OK, r2(need),
                if (openDays.isNotEmpty()) TimeExact.ratioHours(need, openDays.size.toLong()) else null,
                !TimeExact.centiAbove(need, roomUp))
        } else null

        val mustInform = TimeExact.centiAbove(current, limitSec)
        val age = key.daysUntil(today)
        val targetByDay = LinkedHashMap<String, Double>()
        for (n in 1..monthEnd.dayOfMonth) LocalDate(today.year, today.monthNumber, n).let { targetByDay[it.toString()] = TimeExact.hours(target(it)) }

        return FlexMonitorResult(
            limit = limit, warnFrom = Flextime.WARN_FROM, cap = Flextime.CAP_LIMIT,
            today = today.toString(), monthEnd = monthEnd.toString(), perDay = perDay,
            statement = StatementInfo(r2(base.total), base.keyDate.toString(), base.year, base.month),
            carried = r2(base.carried), carriedUntil = base.carriedUntil?.toString(),
            sinceStatement = r2(since), corrections = r2(corrections), flexDaysTaken = r2(takenFlex),
            changes = changes, unrecordedDays = unrecorded,
            current = r2(current), status = Flextime.status(TimeExact.hours(current)) ?: FlexStatus.OK, overBy = if (mustInform) r2(current - limitSec) else 0.0,
            usualStart = start, endIfTarget = r2(endIfTarget),
            plan = FlexPlan(planDays, r2(room), TimeExact.ratioHours(endWithPlanN, endWithPlanDen), reachable, flexDays, planned),
            countedUntil = key.toString(), statementAgeDays = age, oldStatement = age > OLD_STATEMENT_DAYS,
            maxCredit = MAX_CREDIT_HOURS,
            statementMonth = "${base.year}-${base.month.toString().padStart(2, '0')}",
            // hours the statement credited per day, while corrections of its month still count (entry preview)
            credited = if (base.carriedUntil == null) base.credited.entries.sortedBy { it.key }.associate { it.key.toString() to r2(it.value) } else emptyMap(),
            targetByDay = targetByDay,
            mustInform = mustInform,
            previousOver = previousMonthOver(state, today),
            capInfo = capInfo, negative = negative,
            currentSeconds = current
        )
    }

    /**
     * Before a month is closed (its entries are removed): carry what its days added to the balance. Adds the
     * contribution of the month's entries and of its flextime days to [FlexBalance.carried], moves
     * [FlexBalance.carriedUntil] to the end of the month and drops the month's free days, so the balance does not
     * jump. Returns the new state and the carried hours (null and the unchanged state when there is no balance or
     * nothing of that month counts). The carried hours are kept to the second, so closing month after month never
     * loses or gains anything by rounding.
     */
    fun foldMonth(state: TrackerState, year: Int, month: Int): Pair<TrackerState, Double?> {
        val base = basis(state) ?: return state to null
        if (month !in 1..12) return state to null
        val perDaySec = sec(perDay(state))
        val first = LocalDate(year, month, 1)
        val last = lastDayOf(year, month)
        val isStatementMonth = year == base.year && month == base.month && base.credited.isNotEmpty()
        if (last <= base.countedUntil && !isStatementMonth) return state to null

        val byDay = entriesByDay(state)
        var added = 0L
        for ((day, entries) in byDay) {
            if (day < first || day > last) continue
            dayDelta(base, day, entries, perDaySec)?.let { added += it.first }
        }
        val free = freeDays(state)
        for ((day, kind) in free) {
            if (day >= first && day <= last && kind == FLEX_DAY && day > base.countedUntil && day !in byDay) {
                added -= Flextime.targetSeconds(day, perDaySec)
            }
        }
        val saldo = state.gleitzeitSaldo!!
        val until = if (base.countedUntil > last) base.countedUntil else last
        val folded = state.copy(
            gleitzeitSaldo = saldo.copy(carried = TimeExact.hours(base.carried + added), carriedUntil = until.toString()),
            flexFreeDays = free.filterKeys { it < first || it > last }.entries.sortedBy { it.key }.associate { it.key.toString() to it.value }
        )
        return folded to r2(added)
    }

    /** Sort key of a statement balance: (year, month, key date); missing parts count as oldest. */
    fun statementOrder(balance: FlexBalance?): Triple<Int, Int, String> {
        if (balance == null) return Triple(0, 0, "")
        return Triple(balance.year ?: 0, balance.month ?: 0, if (iso(balance.keyDate) != null) balance.keyDate!! else "")
    }

    /** True when [candidate] is at least as new as [current] (an older statement never replaces a newer balance). */
    fun isNotOlder(candidate: FlexBalance?, current: FlexBalance?): Boolean {
        val a = statementOrder(candidate)
        val b = statementOrder(current)
        return compareValuesBy(a, b, { it.first }, { it.second }, { it.third }) >= 0
    }

    /** Forget everything the monitor is based on (statement balance and free days); the trend keeps its points. */
    fun reset(state: TrackerState): TrackerState = state.copy(gleitzeitSaldo = null, flexFreeDays = emptyMap())

    /**
     * Marks a working day as flextime day or leave for the plan ([kind] = [FLEX_DAY] / [LEAVE]), or back to a working
     * day ([kind] = null or "work").
     */
    fun setFreeDay(state: TrackerState, datum: String, kind: String?): OperationResult {
        val day = iso(datum) ?: return OperationResult(error = "Ungültiges Datum")
        val k = kind?.takeIf { it.isNotEmpty() && it != "work" }
        if (k != null && k !in FREE_KINDS) return OperationResult(error = "Ungültige Art (flex_day, leave)")
        if (k != null && Flextime.targetHours(day, perDay(state)) <= 0) return OperationResult(error = "Kein Arbeitstag")
        val free = freeDays(state).mapKeys { it.key.toString() }.toMutableMap()
        if (k != null) free[day.toString()] = k else free.remove(day.toString())
        return OperationResult(state = state.copy(flexFreeDays = free.entries.sortedBy { it.key }.associate { it.key to it.value }))
    }

    // ---- feedback on entries ----

    /**
     * What the entries of one day add to the balance (the rule of [compute]). [entries] are plain records; for a day
     * after the counted range the target of the day counts, for a corrected day of the statement month the credited hours.
     */
    fun dayContribution(m: FlexMonitorResult, perDay: Double, datum: String, entries: List<WorkEntry>): Double =
        TimeExact.hours(dayContributionSeconds(m, perDay, datum, entries))

    /** [dayContribution] in whole seconds. */
    fun dayContributionSeconds(m: FlexMonitorResult, perDay: Double, datum: String, entries: List<WorkEntry>): Long {
        if (entries.isEmpty()) return 0L
        val day = iso(datum) ?: return 0L
        val credit = creditSeconds(net(entries))
        if (datum > m.countedUntil) return credit - Flextime.targetSeconds(day, sec(perDay))
        if (datum.startsWith(m.statementMonth) && m.credited.isNotEmpty() && !isPlainImport(entries)) {
            val credited = TimeExact.statementSeconds(m.credited[datum] ?: 0.0)
            return if (differsFromStatement(credit, credited)) credit - credited else 0L
        }
        return 0L
    }

    /**
     * The balance after saving the entry form ([datum], [netHours]; [editingId] = the entry being changed), or null
     * without a monitor or a usable date.
     */
    fun previewEntry(state: TrackerState, m: FlexMonitorResult?, datum: String, netHours: Double, editingId: String? = null): EntryPreview? {
        if (m == null || iso(datum) == null || !netHours.isFinite()) return null
        val perDay = perDay(state)
        fun dayOf(d: String) = state.dailyRecords[d] ?: emptyList()
        val others = dayOf(datum).filter { it.id != editingId }
        val probe = WorkEntry("", datum, "", "", 0.0, 0.0, TimeExact.exact(maxOf(0.0, netHours)))
        val before = dayContributionSeconds(m, perDay, datum, dayOf(datum))
        val after = dayContributionSeconds(m, perDay, datum, others + probe)
        var change = after - before
        val old = editingId?.let { id -> state.dailyRecords.values.firstNotNullOfOrNull { list -> list.firstOrNull { it.id == id } } }
        if (old != null && old.datum != datum) {                       // the entry moves to another day
            val a = dayContributionSeconds(m, perDay, old.datum, dayOf(old.datum))
            val b = dayContributionSeconds(m, perDay, old.datum, dayOf(old.datum).filter { it.id != editingId })
            change += b - a
        }
        val afterKey = datum > m.countedUntil
        val dayNet = net(others + probe)
        val counted = afterKey || (datum.startsWith(m.statementMonth) && m.credited.isNotEmpty())
        val currentSeconds = m.currentSeconds ?: sec(m.current)
        return EntryPreview(
            before = m.current, after = r2(currentSeconds + change), change = r2(change), limit = m.limit, net = r2(dayNet), counted = counted,
            basisKind = if (afterKey) FlexChangeKind.AFTER else FlexChangeKind.CORRECTION,
            basis = if (afterKey) Flextime.targetHours(iso(datum)!!, perDay) else (m.credited[datum] ?: 0.0),
            beforeSeconds = currentSeconds, afterSeconds = currentSeconds + change
        )
    }

    /** Ask before saving when the entry takes the balance above the limit and higher than before. */
    fun needsConfirmation(p: EntryPreview?): Boolean {
        if (p == null) return false
        if (p.afterSeconds != null && p.beforeSeconds != null) return isAboveLimit(p) && p.afterSeconds > p.beforeSeconds
        return p.after > p.limit + 0.004 && p.after > p.before + 0.004
    }

    /** True when the balance after the entry is above the limit, decided on two decimals like the statement (as shown). */
    fun isAboveLimit(p: EntryPreview): Boolean = TimeExact.centiAbove(p.afterSeconds ?: sec(p.after), sec(p.limit))
}

enum class FlexChangeKind { AFTER, CORRECTION }

/** One day counted since the statement: [soll] for a day after it ([FlexChangeKind.AFTER]), [credited] for a correction. */
data class FlexChange(
    val datum: String, val net: Double, val delta: Double, val soll: Double?, val credited: Double?, val kind: FlexChangeKind
)

/** One open working day of the plan: at most [maxNet] hours net, leave at [latestEnd] when starting at [start]. */
data class PlanDay(
    val datum: String, val weekday: Int, val soll: Double, val maxNet: Double, val delta: Double, val start: String, val latestEnd: String?
)

/** A day marked as [FlexMonitor.FLEX_DAY] or [FlexMonitor.LEAVE] from today on. */
data class PlannedFreeDay(val datum: String, val kind: String, val soll: Double)

/** Alternative to shorter days: take [days] flextime days, then the month ends at [endBalance]. */
data class FlexDaysAlternative(val need: Double, val days: Int, val possible: Boolean, val endBalance: Double)

data class FlexPlan(
    val days: List<PlanDay>, val room: Double, val endBalance: Double, val reachable: Boolean,
    val flexDays: FlexDaysAlternative?, val plannedFree: List<PlannedFreeDay>
)

data class StatementInfo(val total: Double, val keyDate: String, val year: Int, val month: Int)

/** The month before this one ended at [total], above the limit. */
data class PreviousOver(val year: Int, val month: Int, val total: Double)

/** The balance is [overNow] hours above 60 h (cut off at the end of the month). */
data class CapInfo(val overNow: Double)

/** Below -40 h: [need] hours missing to end the month above -40 h ([perDay] per open day; null without open days). */
data class NegativeInfo(val status: FlexStatus, val need: Double, val perDay: Double?, val reachable: Boolean)

data class FlexMonitorResult(
    val limit: Double,
    val warnFrom: Double,
    val cap: Double,
    val today: String,
    val monthEnd: String,
    val perDay: Double,
    val statement: StatementInfo,
    val carried: Double,
    val carriedUntil: String?,
    val sinceStatement: Double,
    val corrections: Double,
    val flexDaysTaken: Double,
    val changes: List<FlexChange>,
    val unrecordedDays: List<String>,
    val current: Double,
    val status: FlexStatus,
    val overBy: Double,
    val usualStart: String,
    val endIfTarget: Double,
    val plan: FlexPlan,
    val countedUntil: String,
    val statementAgeDays: Int,
    val oldStatement: Boolean,
    val maxCredit: Double,
    val statementMonth: String,
    val credited: Map<String, Double>,
    val targetByDay: Map<String, Double>,
    /** The balance really is above 40 h: the supervisor has to be informed. */
    val mustInform: Boolean,
    val previousOver: PreviousOver?,
    val capInfo: CapInfo?,
    val negative: NegativeInfo?,
    /** The exact balance today in seconds ([current] is rounded for display); null in results built elsewhere. */
    val currentSeconds: Long? = null
)

/**
 * What saving the entry form does to the balance: from [before] to [after] ([change]); [net] = net hours of the day,
 * [basis] = its target ([FlexChangeKind.AFTER]) or what the statement credited ([FlexChangeKind.CORRECTION]);
 * [counted] = false when the day is in the statement and does not count again.
 */
data class EntryPreview(
    val before: Double, val after: Double, val change: Double, val limit: Double, val net: Double,
    val counted: Boolean, val basisKind: FlexChangeKind, val basis: Double,
    /** The exact balances in seconds ([before]/[after] are rounded for display); null in previews built elsewhere. */
    val beforeSeconds: Long? = null, val afterSeconds: Long? = null
)
