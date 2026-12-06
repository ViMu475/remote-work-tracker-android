package com.remotework.tracker

import kotlinx.datetime.LocalDate

/**
 * One statement the user picked for the batch import. [text] is the text of the PDF, or null when it could not be
 * read ([readError] says why). [isPdf] is false for a file that is no PDF (it is not read at all), [sizeBytes] is the
 * size reported by the system (null when unknown): a file over [StatementBatch.MAX_FILE_BYTES] is not read either.
 */
data class BatchFile(
    val name: String,
    val text: String?,
    val sizeBytes: Long? = null,
    val isPdf: Boolean = true,
    val readError: String? = null
)

/** An error or a warning of the batch import: [code] (see [StatementBatch.ERRORS]/[StatementBatch.WARNINGS]), day, detail. */
data class BatchIssue(val code: String, val date: String? = null, val detail: String? = null)

/** Days, bookings and hours (exact seconds) of the bookings of one statement month. */
data class BatchSummary(val days: Int, val sessions: Int, val netSeconds: Long, val remoteSeconds: Long)

enum class BatchStatus { OK, WARNING, ERROR }

/**
 * What the batch import found in one statement: its month ([year]/[month], null when it could not be recognised),
 * the bookings, the flextime balance, the days for the statement check and its findings, and the errors (the month
 * is never imported) and warnings (imported only after the user confirmed).
 */
data class BatchReport(
    val filename: String,
    val year: Int? = null,
    val month: Int? = null,
    val errors: List<BatchIssue> = emptyList(),
    val warnings: List<BatchIssue> = emptyList(),
    val entries: List<ParsedWorkEntry> = emptyList(),
    val flexBalance: FlexBalance? = null,
    val details: StatementDetails? = null,
    val findings: List<CheckFinding> = emptyList(),
    val summary: BatchSummary? = null
) {
    /** "YYYY-MM" of the statement month, null when unknown. */
    val key: String? get() = if (year != null && month != null) "$year-${month.toString().padStart(2, '0')}" else null
    val status: BatchStatus get() = when {
        errors.isNotEmpty() -> BatchStatus.ERROR
        warnings.isNotEmpty() -> BatchStatus.WARNING
        else -> BatchStatus.OK
    }
}

/** Result of [StatementBatch.analyze]: the reports sorted by month (files without a month last), or a limit [error]. */
data class BatchAnalysis(val reports: List<BatchReport>, val error: String? = null) {
    val months: Int get() = reports.mapNotNull { it.key }.distinct().size
    val days: Int get() = reports.sumOf { it.summary?.days ?: 0 }
    val errorCount: Int get() = reports.sumOf { it.errors.size }
    val warningCount: Int get() = reports.sumOf { it.warnings.size }
}

/** Outcome of one month of [TrackerRepository.importBatch]: imported, or rejected with the [codes] why. */
data class BatchMonthResult(
    val key: String?,
    val filename: String,
    val imported: Boolean,
    /** Rejected: the error codes (or "needs_confirmation" plus the warnings); imported: the confirmed warnings. */
    val codes: List<String>,
    /** Entries of the month after the import (also own entries that stay). */
    val entries: Int = 0,
    val findings: List<CheckFinding> = emptyList()
)

data class BatchImportResult(val state: TrackerState, val results: List<BatchMonthResult>, val error: String? = null) {
    val imported: Int get() = results.count { it.imported }
    val rejected: Int get() = results.count { !it.imported }
}

/**
 * Import of several time statements at once (port of the desktop `services/statement_import.py`, same rules):
 *
 * 1. [analyze] reads every statement and checks it ([review]): errors reject the month, warnings need the
 *    confirmation of the user. Across the statements: two files for the same month are both an error. With the
 *    saved state: own entries that clash with a booking (error), own entries that stay (warning), a month that is
 *    already in the history (warning).
 * 2. [TrackerRepository.importBatch] imports the chosen months in the order of their statement period: a month
 *    completely or not at all, a newer statement replaces the bookings of an older import of the same month, the
 *    flextime balance comes from the newest statement, the statement check is stored per month.
 *
 * Nothing here touches files: the app reads the PDFs and hands over their text ([BatchFile]).
 */
object StatementBatch {
    const val MAX_FILES = 36                       // three years of monthly statements
    const val MAX_MONTHS = 120
    const val MAX_FILE_BYTES = 10L * 1024 * 1024
    const val MAX_SESSIONS_PER_MONTH = 2000
    const val MAX_NET_SECONDS_PER_DAY = 10L * 3600  // Working Hours Act: more than 10 h is a warning, not an error

    const val TOO_MANY_FILES = "too_many_files"
    const val TOO_MANY_MONTHS = "too_many_months"
    const val NEEDS_CONFIRMATION = "needs_confirmation"

    /** Errors reject the month (the same codes as the desktop app). */
    val ERRORS = listOf("not_pdf", "file_too_large", "parse_failed", "period_unknown", "period_multi_month", "no_sessions",
        "too_many_sessions", "future_month", "future_date", "invalid_date", "date_outside_month", "invalid_time",
        "end_not_after_start", "overlap", "duplicate_month", "overlaps_existing", "invalid_quote")

    /** Warnings need the confirmation of the user. */
    val WARNINGS = listOf("period_from_filename", "non_working_day", "long_day", "replaces_history", "has_manual_entries")

    private val rangeEn = Regex("""from\s+(\d{2})\.(\d{2})\.(\d{4})\s+to\s+(\d{2})\.(\d{2})\.(\d{4})""")
    private val rangeDe = Regex("""vom\s+(\d{2})\.(\d{2})\.(\d{4})\s+bis\s+(\d{2})\.(\d{2})\.(\d{4})""", RegexOption.IGNORE_CASE)
    private val fileDate = Regex("""(\d{4})(\d{2})(\d{2})""")
    private val clock = Regex("""^(\d{1,2}):(\d{2})$""")

    /** The statement period: (year, month, ISO end of the header range or null, source "header" / "filename"). */
    internal data class Period(val year: Int, val month: Int, val end: String?, val source: String)

    internal fun period(text: String, filename: String): Period? {
        (rangeEn.find(text) ?: rangeDe.find(text))?.let { m ->
            val g = m.groupValues
            val month = g[2].toInt()
            if (month in 1..12) return Period(g[3].toInt(), month, "${g[6]}-${g[5]}-${g[4]}", "header")
        }
        val name = filename.substringAfterLast('/')
        fileDate.find(name)?.let { m ->
            val month = m.groupValues[2].toInt()
            if (month in 1..12) return Period(m.groupValues[1].toInt(), month, null, "filename")
        }
        return null
    }

    /** Minutes of "HH:MM" (also "H:MM"), null for anything else. */
    private fun minutes(time: String): Int? {
        val m = clock.matchEntire(time) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        return if (h in 0..23 && min in 0..59) h * 60 + min else null
    }

    private fun isoDate(text: String): LocalDate? = try {
        LocalDate.parse(text).takeIf { it.toString() == text }
    } catch (e: Exception) {
        null
    }

    /** Errors, warnings and summary of the bookings of one month (desktop `review_sessions`). */
    fun reviewSessions(year: Int?, month: Int?, sessions: List<ParsedWorkEntry>, today: LocalDate):
        Triple<List<BatchIssue>, List<BatchIssue>, BatchSummary?> {
        if (year == null || month == null || year !in 1990..2100 || month !in 1..12) {
            return Triple(listOf(BatchIssue("period_unknown")), emptyList(), null)
        }
        val errors = ArrayList<BatchIssue>()
        val warnings = ArrayList<BatchIssue>()
        if (year > today.year || (year == today.year && month > today.monthNumber)) {
            errors.add(BatchIssue("future_month", detail = "$year-${month.toString().padStart(2, '0')}"))
        }
        if (sessions.isEmpty()) return Triple(errors + BatchIssue("no_sessions"), emptyList(), null)
        if (sessions.size > MAX_SESSIONS_PER_MONTH) {
            return Triple(errors + BatchIssue("too_many_sessions", detail = sessions.size.toString()), emptyList(), null)
        }

        class Valid(val s: ParsedWorkEntry, val start: Int, val end: Int)
        val valid = ArrayList<Valid>()
        for (s in sessions) {
            val day = isoDate(s.datum)
            if (day == null) { errors.add(BatchIssue("invalid_date", detail = s.datum)); continue }
            if (day.year != year || day.monthNumber != month) { errors.add(BatchIssue("date_outside_month", date = s.datum)); continue }
            if (day > today) { errors.add(BatchIssue("future_date", date = s.datum)); continue }
            val start = minutes(s.startTime)
            val end = minutes(s.endTime)
            if (start == null || end == null) {
                errors.add(BatchIssue("invalid_time", date = s.datum, detail = "${s.startTime} - ${s.endTime}")); continue
            }
            if (end <= start) {
                errors.add(BatchIssue("end_not_after_start", date = s.datum, detail = "${s.startTime} - ${s.endTime}")); continue
            }
            valid.add(Valid(s, start, end))
        }

        val days = valid.groupBy { it.s.datum }
        var net = 0L
        var remote = 0L
        for (date in days.keys.sorted()) {
            val ordered = days.getValue(date).sortedWith(compareBy({ it.start }, { it.end }))
            if (ordered.zipWithNext().any { (a, b) -> a.end > b.start }) { errors.add(BatchIssue("overlap", date = date)); continue }
            val pauses = TrackerCalculations.assignStatementBreaks(ordered.map { it.s.startTime to it.s.endTime })
            val nets = ordered.mapIndexed { i, v -> TimeExact.netSeconds(v.s.startTime, v.s.endTime, pauses[i]) }
            val dayNet = nets.sum()
            net += dayNet
            remote += ordered.indices.filter { ordered[it].s.isRemote }.sumOf { nets[it] }
            if (dayNet > MAX_NET_SECONDS_PER_DAY) {
                warnings.add(BatchIssue("long_day", date = date, detail = IndustrialTime.centiText(TimeExact.centiHours(dayNet), false)))
            }
            if (!TrackerCalculations.isValidWorkingDay(date).isValid) warnings.add(BatchIssue("non_working_day", date = date))
        }
        return Triple(errors, warnings, BatchSummary(days.size, valid.size, net, remote))
    }

    /**
     * Report for ONE statement (desktop `review_statement`): month, bookings, flextime balance, statement check, and
     * what is wrong with it. Uses only the file itself; [analyze] adds the checks across files and with the state.
     */
    fun review(file: BatchFile, today: LocalDate): BatchReport {
        val name = file.name
        if (!file.isPdf) return BatchReport(name, errors = listOf(BatchIssue("not_pdf")))
        if (file.sizeBytes != null && file.sizeBytes > MAX_FILE_BYTES) return BatchReport(name, errors = listOf(BatchIssue("file_too_large")))
        val text = file.text ?: return BatchReport(name, errors = listOf(BatchIssue("parse_failed", detail = file.readError)))

        val period = period(text, name)
        // a statement without any booking (complete or with one time only) is not readable as a statement
        val probe = period ?: Period(today.year, today.monthNumber, null, "fallback")
        val entries = SapTimeStatementParser.parse(text, probe.year, probe.month)
        val probeDetails = SapTimeStatementParser.parseDetails(text, probe.year, probe.month)
        if (entries.isEmpty() && probeDetails?.days?.none { it.incomplete.isNotEmpty() || it.unreadLines > 0 } != false) {
            return BatchReport(name, errors = listOf(BatchIssue("parse_failed")))
        }

        val errors = ArrayList<BatchIssue>()
        val warnings = ArrayList<BatchIssue>()
        if (period == null) {
            return BatchReport(name, errors = listOf(BatchIssue("period_unknown")), entries = entries)
        }
        if (period.source == "filename") warnings.add(BatchIssue("period_from_filename"))
        val key = "${period.year}-${period.month.toString().padStart(2, '0')}"
        if (period.end != null && period.end.take(7) != key) errors.add(BatchIssue("period_multi_month", detail = period.end))

        val details = probeDetails?.takeIf { it.days.isNotEmpty() || it.messages.isNotEmpty() }
        val findings = details?.let { d -> StatementCheck.check(d, entries.filter { it.datum.startsWith("$key-") }) }
            ?.filter { it.date.startsWith(key) } ?: emptyList()
        val flex = SapTimeStatementParser.parseFlexBalance(text, period.year, period.month)
        val (e, w, summary) = reviewSessions(period.year, period.month, entries, today)
        return BatchReport(name, period.year, period.month, errors + e, warnings + w, entries, flex, details, findings, summary)
    }

    /** Own entries of the month (not from a statement), by day. */
    private fun ownEntries(state: TrackerState, year: Int, month: Int): Map<String, List<WorkEntry>> {
        val prefix = "$year-${month.toString().padStart(2, '0')}-"
        return state.dailyRecords.filterKeys { it.startsWith(prefix) }
            .mapValues { (_, list) -> list.filter { it.source != SOURCE_PDF_IMPORT } }
            .filterValues { it.isNotEmpty() }
    }

    /**
     * What depends on the saved state (desktop `state_issues`): own entries that a booking overlaps without having
     * exactly its times (error per day), own entries that stay (warning), a month already in the history (warning).
     */
    fun stateIssues(state: TrackerState, year: Int, month: Int, sessions: List<ParsedWorkEntry>): Pair<List<BatchIssue>, List<BatchIssue>> {
        val keys = sessions.map { Triple(it.datum, it.startTime, it.endTime) }.toSet()
        // an own entry with exactly the times of a booking is confirmed by it, not a clash
        val own = ownEntries(state, year, month)
            .mapValues { (date, list) -> list.filter { Triple(date, it.startTime, it.endTime) !in keys } }
            .filterValues { it.isNotEmpty() }
        val clashes = sessions.filter { s ->
            TrackerCalculations.checkTimeOverlap(s.datum, s.startTime, s.endTime, own[s.datum] ?: emptyList()) != null
        }.map { it.datum }.toSortedSet()
        val errors = clashes.map { BatchIssue("overlaps_existing", date = it) }
        val warnings = ArrayList<BatchIssue>()
        val ownCount = own.values.sumOf { it.size }
        if (ownCount > 0 && clashes.isEmpty()) warnings.add(BatchIssue("has_manual_entries", detail = ownCount.toString()))
        val monthName = MonthNames.getMonthName(month)
        if (state.monatlicheHistorie.any { it.monat == monthName && it.jahr == year }) warnings.add(BatchIssue("replaces_history"))
        return errors to warnings
    }

    /**
     * Reviews every file (see [review]), marks two files of the same month as errors, adds what the saved [state]
     * knows, and sorts by month (files without a month last, then by file name). More than [MAX_FILES] files are
     * refused as a whole ([BatchAnalysis.error]).
     */
    fun analyze(files: List<BatchFile>, state: TrackerState, today: LocalDate): BatchAnalysis {
        if (files.isEmpty()) return BatchAnalysis(emptyList())
        if (files.size > MAX_FILES) return BatchAnalysis(emptyList(), TOO_MANY_FILES)
        var reports = files.map { review(it, today) }
        val byKey = reports.withIndex().filter { it.value.key != null }.groupBy { it.value.key }
        val duplicates = HashMap<Int, String>()
        for ((_, group) in byKey) {
            if (group.size < 2) continue
            for (r in group) duplicates[r.index] = group.filter { it.index != r.index }.joinToString(", ") { it.value.filename }
        }
        reports = reports.mapIndexed { i, r ->
            var out = duplicates[i]?.let { r.copy(errors = r.errors + BatchIssue("duplicate_month", detail = it)) } ?: r
            if (out.key != null && out.errors.isEmpty()) {
                val (e, w) = stateIssues(state, out.year!!, out.month!!, out.entries)
                out = out.copy(errors = out.errors + e, warnings = out.warnings + w)
            }
            out
        }
        val sorted = reports.sortedWith(compareBy<BatchReport>({ it.key == null }, { it.key ?: "" }, { it.filename }))
        return BatchAnalysis(sorted)
    }
}
