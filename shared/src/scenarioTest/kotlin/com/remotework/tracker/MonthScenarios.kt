package com.remotework.tracker

import kotlinx.datetime.LocalDate

/**
 * Release 1.3.2: realistic month scenarios (December 2026, "today" = Sunday 06.12.2026), the same as the desktop test
 * tests/test_month_scenarios_132.py. The driver does what the app's screens do (statement import with the statement
 * check, entry dialog with seconds and MM:SS / H:MM:SS fields, edit, delete, "checked", month switch) and sums every
 * step up in a snapshot of the same form as the desktop: day IZ and split, entries, month totals, quota, flextime
 * monitor, findings. Used by MonthScenarioTest (JVM, statement text) and MonthScenarioInstrumentedTest (device, the
 * statement as a real PDF read by PDFBox). All values are INVENTED.
 *
 *     S1 statement for 01.-02.12., the other days typed (seconds, MM:SS break, mixed H:MM:SS, remote + office day)
 *     S2 typed entries first, then a statement, a newer statement that extends the range, the older one again
 *     S3 edit and delete with seconds, an edited import
 *     S4 rounding edges, overnight entry, break rule at 6 h / 9 h +-1 s (November)
 *     S5 statement check: findings, settled by typed entries, checked / unchecked, IZ = credited hours
 *     S6 month switch November / December
 */
class ParsedStatement(val entries: List<ParsedWorkEntry>, val flexBalance: FlexBalance?, val details: StatementDetails?) {
    companion object {
        /** What PdfParser makes of the text of a statement. */
        fun fromText(text: String): ParsedStatement = ParsedStatement(
            SapTimeStatementParser.parse(text), SapTimeStatementParser.parseFlexBalance(text),
            SapTimeStatementParser.parseDetails(text)?.takeIf { it.days.isNotEmpty() }
        )
    }
}

object MonthScenarioData {
    val TODAY = LocalDate(2026, 12, 6)
    private val weekdays = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
    const val R = "Remote Work"
    const val O = "At work"

    class Booking(val start: String, val end: String, val hours: Double, val kind: String)

    private fun num(h: Double): String {
        val a = kotlin.math.abs(h)
        val c = kotlin.math.round(a * 100).toLong()
        return "${c / 100},${(c % 100).toString().padStart(2, '0')}" + if (h < 0) "-" else ""
    }

    /** A statement of December 2026: day -> (credited hours, bookings). */
    fun statement(keyDate: String, days: Map<Int, Pair<Double, List<Booking>>>, flex: Triple<Double, Double, Double>): List<String> {
        val out = mutableListOf("TimeStatement", "from 01.12.2026 to 31.12.2026", "Day from to Hrs Plnd Skel. Time Flex OT")
        for (day in days.keys.sorted()) {
            val (credited, bookings) = days.getValue(day)
            val label = "${day.toString().padStart(2, '0')} ${weekdays[LocalDate(2026, 12, day).dayOfWeek.ordinal]}"
            if (bookings.isEmpty()) {
                out += "$label ${num(0.0)} ${num(8.0)} ${num(0.0)} ${num(-8.0)} ${num(0.0)} ZA01"
                continue
            }
            val b = bookings[0]
            out += "$label Time Postings : ${b.kind} ${b.start} ${b.end} ${num(b.hours)} ${num(8.0)} ${num(credited)} " +
                "${num(credited - 8)} ${num(0.0)} ZA01"
            bookings.drop(1).forEach { out += "Time Postings : ${it.kind} ${it.start} ${it.end} ${num(it.hours)}" }
        }
        out += "Monthly Overview for Key Date $keyDate"
        out += listOf("Flex. Bal. Prev. Period ${num(flex.first)}", "Flextime Bal. Curr. Period ${num(flex.second)}",
            "Flextime Balance Total ${num(flex.third)}")
        return out
    }

    val P1 = statement("02.12.2026", mapOf(1 to (8.25 to listOf(Booking("07:30", "16:15", 8.75, R))),
        2 to (8.25 to listOf(Booking("08:00", "12:00", 4.0, O), Booking("12:45", "17:00", 4.25, O)))), Triple(12.5, 0.5, 13.0))
    val P2A = statement("02.12.2026", mapOf(1 to (8.0 to listOf(Booking("08:00", "16:30", 8.5, O))),
        2 to (8.0 to listOf(Booking("08:00", "16:30", 8.5, R)))), Triple(5.0, 0.0, 5.0))
    val P2B = statement("04.12.2026", mapOf(1 to (8.25 to listOf(Booking("08:00", "16:45", 8.75, O))),
        2 to (8.08 to listOf(Booking("07:55", "16:30", 8.58, R))), 3 to (7.75 to listOf(Booking("07:45", "16:00", 8.25, R))),
        4 to (8.42 to listOf(Booking("08:10", "17:05", 8.92, O)))), Triple(5.0, 0.5, 5.5))
    val P5 = statement("04.12.2026", mapOf(1 to (4.5 to listOf(Booking("08:00", "12:30", 4.5, R))), 2 to (0.0 to emptyList()),
        3 to (8.0 to listOf(Booking("08:00", "16:30", 8.8, O))),
        4 to (8.0 to listOf(Booking("08:00", "11:00", 3.0, R), Booking("13:00", "18:00", 5.0, O)))), Triple(-2.0, -3.5, -5.5))

    /** date, start, end, break, location, remote share */
    val S4 = listOf(
        listOf("2026-11-16", "08:00:00", "16:30:17", "30", "remote", ""),
        listOf("2026-11-17", "08:00:00", "16:30:18", "30", "remote", ""),
        listOf("2026-11-18", "22:15:10", "06:05:40", "45:00", "remote", ""),
        listOf("2026-11-19", "08:00:00", "14:00:00", "0", "remote", ""),
        listOf("2026-11-20", "08:00:00", "13:59:59", "0", "remote", ""),
        listOf("2026-11-23", "08:00:00", "14:00:01", "29:59", "remote", ""),
        listOf("2026-11-24", "08:00:00", "14:00:01", "30:00", "remote", ""),
        listOf("2026-11-25", "07:00:00", "16:00:00", "30:00", "remote", ""),
        listOf("2026-11-26", "07:00:00", "15:59:59", "30", "remote", ""),
        listOf("2026-11-27", "07:00:00", "16:00:01", "44:59", "remote", ""),
        listOf("2026-11-30", "07:00:00", "16:00:01", "45:00", "mixed", "3:59:59")
    )
}

class MonthScenarioDriver(
    private val repo: TrackerRepository,
    private val read: (List<String>) -> ParsedStatement,
    private val today: LocalDate = MonthScenarioData.TODAY
) {
    /** An empty December 2026 (quota 40 %, 8 h a day), as a new installation on 06.12.2026 starts. */
    var state: TrackerState = repo.recalculateMonthlyTotals(TrackerState(
        aktuellerMonat = "Dezember", aktuellesJahr = 2026,
        currentMonthData = MonthData("Dezember", 2026, 40.0, 0.0, 0.0, 0.0, 0.0),
        currentQuartal = "Q4/2026", individuelleQuoteProzent = 40.0
    ))
        private set

    private fun fail(message: String): Nothing = throw IllegalStateException(message)

    /** The entry dialog: break "M", "M,5" or "MM:SS"; remote share (mixed) as decimal hours or "H:MM[:SS]". */
    fun add(datum: String, start: String, end: String, pause: String, location: String, remote: String = "") {
        val p = IndustrialTime.parsePauseMinutes(pause) ?: fail("break $pause")
        val r = if (location == WorkLocations.MIXED) IndustrialTime.parseRemoteHours(remote) ?: fail("remote $remote") else null
        val next = repo.addWorkEntry(state, datum, start, end, p, r, location).state ?: fail("rejected $datum $start")
        state = repo.switchToMonth(next, datum.substring(0, 4).toInt(), datum.substring(5, 7).toInt())   // as the app does
    }

    private fun entry(datum: String, start: String): WorkEntry =
        state.dailyRecords[datum]?.firstOrNull { it.startTime == start } ?: fail("no entry $datum $start")

    fun edit(datum: String, start: String, newStart: String, newEnd: String, pause: String, location: String, remote: String = "") {
        val p = IndustrialTime.parsePauseMinutes(pause) ?: fail("break $pause")
        val r = if (location == WorkLocations.MIXED) IndustrialTime.parseRemoteHours(remote) ?: fail("remote $remote") else null
        state = repo.updateEntry(state, entry(datum, start).id, datum, newStart, newEnd, p, r, location).state ?: fail("rejected edit")
    }

    fun delete(datum: String, start: String) {
        state = repo.deleteEntry(state, entry(datum, start).id)
    }

    fun ack(date: String, code: String, on: Boolean = true) {
        state = if (on) repo.acknowledgeFinding(state, date, code) else repo.unacknowledgeFinding(state, date, code)
    }

    fun view(year: Int, month: Int) {
        state = repo.switchToMonth(state, year, month)
    }

    /** The import dialog: the statement check of the parsed statement, then the import; shows the statement's month. */
    fun importStatement(lines: List<String>): Map<String, Any?> {
        val parsed = read(lines)
        val findings = parsed.details?.let { d -> StatementCheck.check(d, parsed.entries.filter { it.datum.startsWith(d.monthKey + "-") }) } ?: emptyList()
        val result = repo.importStatement(state, parsed.entries, parsed.flexBalance, details = parsed.details)
        state = result.state
        (parsed.entries.maxOfOrNull { it.datum } ?: parsed.details?.let { "${it.monthKey}-01" })?.let {
            state = repo.switchToMonth(state, it.substring(0, 4).toInt(), it.substring(5, 7).toInt())
        }
        return mapOf(
            "added" to result.imported - result.corrected - result.confirmed, "corrected" to result.corrected,
            "confirmed" to result.confirmed, "errors" to result.errors, "findings" to findings.map { "${it.date}|${it.code}" }
        )
    }

    fun after(result: Map<String, Any?>, monthKey: String): Map<String, Any?> = snapshot(monthKey) + ("result" to result)

    fun snapshot(monthKey: String): Map<String, Any?> {
        val days = sortedMapOf<String, Any?>()
        for ((datum, list) in state.dailyRecords.toSortedMap()) {
            if (!datum.startsWith("$monthKey-") || list.isEmpty()) continue
            val entries = list.sortedBy { TimeExact.clockSeconds(it.startTime) ?: Long.MAX_VALUE }
            val first = IndustrialTime.firstOfDay(list)!!
            val iz = IndustrialTime.entryIz(first, list)
            val (net, remote) = IndustrialTime.daySeconds(list)
            days[datum] = mapOf(
                "iz" to IndustrialTime.centiText(iz.centi, true),
                "split" to if (iz.mixed) listOf(IndustrialTime.centiText(iz.remoteCenti!!, true), IndustrialTime.centiText(iz.officeCenti!!, true)) else null,
                "exact" to IndustrialTime.durationText(iz.seconds),
                "netSeconds" to net, "remoteSeconds" to remote,
                "entries" to entries.map { e ->
                    listOf(e.startTime, e.endTime, TimeExact.minuteSeconds(e.pauseMinutes).toString(),
                        TimeExact.entryNetSeconds(e).toString(), TimeExact.entryRemoteSeconds(e).toString(), e.location ?: "",
                        if (e.source == SOURCE_PDF_IMPORT) "pdf" else "manual",
                        if (e.edited) "edited" else "", if (e.pauseWarning != null) "warn" else "").joinToString("|")
                }
            )
        }
        val m = state.currentMonthData
        val remoteSec = TimeExact.seconds(m.istRemoteStundenLaufend)
        val month = mapOf(
            "key" to "${m.jahr}-${MonthNames.getMonthNumber(m.monat).toString().padStart(2, '0')}",
            "istSeconds" to TimeExact.seconds(m.istArbeitszeitLaufend), "remoteSeconds" to remoteSec,
            "soll" to de2(m.sollStundenGesamt), "maxRemote" to de2(m.maxRemoteStunden),
            "ist" to de2(TimeExact.round2(m.istArbeitszeitLaufend)), "remote" to de2(TimeExact.round2(m.istRemoteStundenLaufend)),
            "quotaPct" to de2(m.tatsaechlicheRemoteQuote),
            // the room on the overview: shown maximum minus shown remote hours (Dashboard.remainingRemoteHours)
            "room" to de2((TimeExact.centiHours(TimeExact.seconds(m.maxRemoteStunden)) - TimeExact.centiHours(remoteSec)) / 100.0)
        )
        val f = FlexMonitor.compute(state, today)
        val flex = f?.let {
            mapOf(
                "current" to de2(it.current), "since" to de2(it.sinceStatement), "corrections" to de2(it.corrections),
                "countedUntil" to it.countedUntil, "usualStart" to it.usualStart, "room" to de2(it.plan.room),
                "endBalance" to de2(it.plan.endBalance), "reachable" to it.plan.reachable, "unrecorded" to it.unrecordedDays,
                "changes" to it.changes.map { c -> "${c.datum} ${c.kind.name.lowercase()} ${de2(c.delta)}" },
                "plan" to it.plan.days.map { p -> "${p.datum} ${de2(p.maxNet)} ${p.latestEnd}" }
            )
        }
        val check = state.statementChecks[monthKey]
        val findings = check?.findings?.map { "${it.date}|${it.code}|${it.level.name.lowercase()}|${if (check.isAcknowledged(it)) "checked" else "open"}" } ?: emptyList()
        return mapOf("days" to days, "month" to month, "flex" to flex, "findings" to findings)
    }

    companion object {
        fun de2(v: Double): String {
            val c = kotlin.math.round(v * 100).toLong()       // values here are already rounded to 2 decimals
            val a = kotlin.math.abs(c)
            return (if (c < 0) "-" else "") + "${a / 100},${(a % 100).toString().padStart(2, '0')}"
        }
    }
}

object MonthScenarios {
    private const val D = "2026-12"

    fun s1(d: MonthScenarioDriver): Map<String, Map<String, Any?>> {
        val out = linkedMapOf("S1.import" to d.after(d.importStatement(MonthScenarioData.P1), D))
        d.add("2026-12-03", "07:15:30", "11:45:15", "0", "remote")
        d.add("2026-12-03", "12:30:00", "16:47:44", "15:30", "office")
        d.add("2026-12-04", "07:58:41", "16:43:05", "30:20", "mixed", "4:12:33")
        out["S1.month"] = d.snapshot(D)
        return out
    }

    fun s2s3(d: MonthScenarioDriver): Map<String, Map<String, Any?>> {
        val out = linkedMapOf<String, Map<String, Any?>>()
        d.add("2026-12-01", "08:00", "16:30", "30", "office")
        d.add("2026-12-02", "08:00:17", "16:30:00", "30", "remote")
        d.add("2026-12-03", "07:45:00", "16:00:30", "30:00", "remote")
        out["S2.manual"] = d.snapshot(D)
        out["S2.statementA"] = d.after(d.importStatement(MonthScenarioData.P2A), D)
        d.delete("2026-12-02", "08:00:17")
        out["S2.deleted"] = d.snapshot(D)
        out["S2.statementB"] = d.after(d.importStatement(MonthScenarioData.P2B), D)
        out["S2.olderAgain"] = d.after(d.importStatement(MonthScenarioData.P2A), D)
        out["S2.newerAgain"] = d.after(d.importStatement(MonthScenarioData.P2B), D)
        d.edit("2026-12-03", "07:45", "07:44:50", "16:00:00", "30", "remote")
        out["S3.editManual"] = d.snapshot(D)
        d.edit("2026-12-04", "08:10", "08:10:00", "17:20:30", "30", "office")
        out["S3.editImport"] = d.snapshot(D)
        d.delete("2026-12-04", "08:10")
        out["S3.deleteImport"] = d.snapshot(D)
        return out
    }

    fun s4(d: MonthScenarioDriver): Map<String, Map<String, Any?>> {
        for (e in MonthScenarioData.S4) d.add(e[0], e[1], e[2], e[3], e[4], e[5])
        d.view(2026, 11)
        return linkedMapOf("S4.november" to d.snapshot("2026-11"))
    }

    fun s5(d: MonthScenarioDriver): Map<String, Map<String, Any?>> {
        val out = linkedMapOf("S5.import" to d.after(d.importStatement(MonthScenarioData.P5), D))
        d.add("2026-12-02", "08:00:00", "16:30:45", "30", "remote")
        d.add("2026-12-01", "13:15:00", "17:00:20", "0", "office")
        out["S5.fixed"] = d.snapshot(D)
        d.ack("2026-12-03", "HOURS_MISMATCH")
        out["S5.checked"] = d.snapshot(D)
        d.ack("2026-12-03", "HOURS_MISMATCH", on = false)
        out["S5.unchecked"] = d.snapshot(D)
        d.edit("2026-12-04", "13:00", "13:00:00", "18:20:30", "0", "office")
        out["S5.editImport"] = d.snapshot(D)
        d.delete("2026-12-01", "13:15")
        out["S5.deleteFix"] = d.snapshot(D)
        return out
    }

    fun s6(d: MonthScenarioDriver): Map<String, Map<String, Any?>> {
        s1(d)
        d.add("2026-11-27", "07:30:00", "15:45:45", "30:15", "office")
        d.add("2026-11-30", "08:00:00", "16:30:30", "30", "remote")
        d.view(2026, 11)
        val out = linkedMapOf("S6.november" to d.snapshot("2026-11"))
        d.view(2026, 12)
        out["S6.december"] = d.snapshot(D)
        return out
    }

    /** All scenarios, each on its own empty state ([newDriver] is called once per scenario). */
    fun all(newDriver: () -> MonthScenarioDriver): Map<String, Map<String, Any?>> {
        val out = linkedMapOf<String, Map<String, Any?>>()
        for (run in listOf(::s1, ::s2s3, ::s4, ::s5, ::s6)) out.putAll(run(newDriver()))
        return out
    }

    /** The snapshots as JSON (keys sorted), the same form as the desktop's RW_SCENARIO_OUT file. */
    fun toJson(value: Any?): String = when (value) {
        null -> "null"
        is String -> "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        is Boolean, is Int, is Long -> value.toString()
        is Map<*, *> -> value.entries.sortedBy { it.key.toString() }.joinToString(",", "{", "}") { toJson(it.key.toString()) + ":" + toJson(it.value) }
        is List<*> -> value.joinToString(",", "[", "]") { toJson(it) }
        else -> toJson(value.toString())
    }
}
