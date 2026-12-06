package com.remotework.tracker

import kotlinx.datetime.Clock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

expect class LocalStorage {
    fun save(key: String, value: String)
    fun load(key: String): String?
    fun clear(key: String)
}

class TrackerRepository(private val storage: LocalStorage) {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val stateKey = "tracker_state"

    fun loadState(): TrackerState {
        val stored = storage.load(stateKey)
        return if (stored != null) {
            try {
                refreshCurrentTarget(json.decodeFromString<TrackerState>(stored))
            } catch (e: Exception) {
                createDefaultState()
            }
        } else {
            createDefaultState()
        }
    }

    /**
     * The target hours of the viewed month are derived values. A state saved by an older version (before the
     * special days 24/31 Dec, or with another holiday table) would keep showing the old figures, so they are
     * recalculated on every load. Closed months in the history are NOT touched: they are a snapshot of what
     * applied when they were closed (target hours per day or quota may have been different then).
     */
    internal fun refreshCurrentTarget(state: TrackerState): TrackerState {
        val m = state.currentMonthData
        if (m.monat !in MonthNames.german) return state
        val sollSeconds = TrackerCalculations.sollSecondsMonth(m.jahr, MonthNames.getMonthNumber(m.monat), state.sollStundenProTag)
        val soll = TimeExact.hours(sollSeconds)
        val maxRemote = maxRemoteHours(sollSeconds, state.individuelleQuoteProzent)
        val quote = TimeExact.percent(TimeExact.seconds(m.istRemoteStundenLaufend), sollSeconds)
        if (m.sollStundenGesamt == soll && m.maxRemoteStunden == maxRemote &&
            m.individuelleQuote == state.individuelleQuoteProzent && m.tatsaechlicheRemoteQuote == quote) return state
        return state.copy(currentMonthData = m.copy(
            sollStundenGesamt = soll, maxRemoteStunden = maxRemote,
            individuelleQuote = state.individuelleQuoteProzent, tatsaechlicheRemoteQuote = quote
        ))
    }

    /** The remote limit of a month: [quotePercent] of its target time, to the second. */
    private fun maxRemoteHours(sollSeconds: Long, quotePercent: Double): Double =
        TimeExact.hours(TimeExact.scalePercent(sollSeconds, quotePercent))

    /** Remote and total seconds of the entries of [year]/[month], added up in whole seconds. */
    private fun monthSeconds(records: Map<String, List<WorkEntry>>, year: Int, month: Int): Pair<Long, Long> {
        var remote = 0L
        var total = 0L
        for ((datum, entries) in records) {
            val parts = datum.split("-")
            if (parts.size != 3) continue
            if (parts[0].toIntOrNull() != year || parts[1].toIntOrNull() != month) continue
            for (entry in entries) {
                remote += TimeExact.entryRemoteSeconds(entry)
                total += TimeExact.entryNetSeconds(entry)
            }
        }
        return remote to total
    }

    fun saveState(state: TrackerState) {
        storage.save(stateKey, json.encodeToString(state))
    }

    fun clearAll() {
        storage.clear(stateKey)
    }

    private val locationKey = "last_location"

    /** The work location chosen for the last new entry ([WorkLocations.REMOTE] by default). */
    fun loadLastLocation(): String = storage.load(locationKey)?.takeIf { it in WorkLocations.ALL } ?: WorkLocations.REMOTE

    fun saveLastLocation(location: String) {
        if (location in WorkLocations.ALL) storage.save(locationKey, location)
    }

    private fun createDefaultState(): TrackerState {
        val currentDate = TrackerCalculations.getCurrentDate()
        val currentMonth = MonthNames.getMonthName(currentDate.monthNumber)
        val currentYear = currentDate.year
        val sollStunden = 8.0
        val quote = 40.0

        val sollSeconds = TrackerCalculations.sollSecondsMonth(currentYear, currentDate.monthNumber, sollStunden)
        val sollGesamt = TimeExact.hours(sollSeconds)
        val maxRemote = maxRemoteHours(sollSeconds, quote)

        return TrackerState(
            aktuellerMonat = currentMonth,
            aktuellesJahr = currentYear,
            currentMonthData = MonthData(
                monat = currentMonth,
                jahr = currentYear,
                individuelleQuote = quote,
                sollStundenGesamt = sollGesamt,
                maxRemoteStunden = maxRemote,
                istRemoteStundenLaufend = 0.0,
                istArbeitszeitLaufend = 0.0
            ),
            currentQuartal = TrackerCalculations.getQuartalForMonth(currentMonth, currentYear),
            individuelleQuoteProzent = quote,
            sollStundenProTag = sollStunden
        )
    }

    /** Returns an error message for invalid times, pause or remote hours, otherwise null. */
    private fun validateEntryInput(
        startTime: String, endTime: String, pauseMinutes: Double, remoteHours: Double?, location: String? = null
    ): String? {
        if (!TrackerCalculations.isValidTime(startTime) || !TrackerCalculations.isValidTime(endTime) ||
            startTime == endTime
        ) return "Ungültige Zeitangabe!"
        if (!pauseMinutes.isFinite() || pauseMinutes < 0) return "Ungültige Pause!"
        if (location != null && location !in WorkLocations.ALL) return "Ungültiger Arbeitsort"
        // a remote or office day ignores stray remote hours
        val readsHours = location == null || location == WorkLocations.MIXED
        if (readsHours && remoteHours != null && (!remoteHours.isFinite() || remoteHours < 0)) return "Ungültige Remote-Stunden!"
        if (location == WorkLocations.MIXED && remoteHours == null) return "Remote-Stunden fehlen (gemischter Tag)"
        return null
    }

    /**
     * (remote hours, location) of an entry with [net] hours, or an error text. [location] is remote, office or mixed;
     * only a mixed day reads [remoteHours]. Without a location the older rule applies: [remoteHours], null meaning
     * the whole day remote; the location then follows from the hours.
     */
    private fun remoteFor(location: String?, remoteHours: Double?, net: Double): Pair<Pair<Double, String>?, String?> {
        when (location) {
            WorkLocations.REMOTE -> return (net to WorkLocations.REMOTE) to null
            WorkLocations.OFFICE -> return (0.0 to WorkLocations.OFFICE) to null
        }
        // compared and stored in whole seconds
        val remote = TimeExact.exact(remoteHours ?: net)
        if (TimeExact.seconds(remote) > TimeExact.seconds(net)) {
            return null to "Remote-Stunden (${TimeExact.round2(remote)} h) > Netto (${TimeExact.round2(net)} h)"
        }
        return (remote to WorkLocations.fromHours(remote, net)) to null
    }

    fun addWorkEntry(
        state: TrackerState,
        datum: String,
        startTime: String,
        endTime: String,
        pauseMinutes: Double,
        remoteHours: Double?,
        location: String? = null
    ): OperationResult {
        val result = addEntry(state, datum, startTime, endTime, pauseMinutes, remoteHours, null, location)
        return result.state?.let { OperationResult(state = acknowledgeFixedDay(it, datum)) } ?: result
    }

    /**
     * A statement balance with only plausible figures: NaN / absurdly large numbers, a damaged key date, damaged
     * credited days and carried hours are dropped. Null without any usable figure.
     */
    fun cleanFlexBalance(balance: FlexBalance?): FlexBalance? {
        if (balance == null) return null
        fun ok(v: Double?) = v?.takeIf { it.isFinite() && kotlin.math.abs(it) < 10000.0 }
        val credited = LinkedHashMap<String, Double>()
        for ((day, h) in balance.credited.entries.take(62)) {
            val d = FlexMonitor.iso(day) ?: continue
            if (h.isFinite() && h in -24.0..24.0) credited[d.toString()] = TimeExact.round2Decimal(h)
        }
        val clean = balance.copy(
            previous = ok(balance.previous), current = ok(balance.current), total = ok(balance.total),
            keyDate = FlexMonitor.iso(balance.keyDate)?.toString(), credited = credited,
            // carried hours are a sum of exact days: kept to the second (statement figures have two decimals)
            carried = ok(balance.carried)?.let { TimeExact.exact(it) },
            carriedUntil = FlexMonitor.iso(balance.carriedUntil)?.toString()
        )
        if (clean.previous == null && clean.current == null && clean.total == null) return null
        return clean
    }

    /**
     * Stores the flextime balance read from a statement. Figures that are not plausible (NaN, absurdly large)
     * are dropped; without any usable figure the state stays unchanged. A statement starts a fresh balance (hours
     * carried from closed months are dropped), and an older statement (year, month, key date) never replaces the
     * balance of a newer one; it still gets its point in the flextime trend.
     */
    fun withFlexBalance(state: TrackerState, balance: FlexBalance?): TrackerState {
        val clean = cleanFlexBalance(balance)?.copy(carried = null, carriedUntil = null) ?: return state
        val newer = FlexMonitor.isNotOlder(clean, state.gleitzeitSaldo)
        // the latest balance for the dashboard and the monitor, and the figures of this month for the flextime trend
        return Flextime.record(if (newer) state.copy(gleitzeitSaldo = clean) else state, clean)
    }

    /**
     * Same as [addWorkEntry] for entries read from a statement: marked as imported and without a
     * break warning (the pause is the break the time system deducted).
     */
    fun importWorkEntry(
        state: TrackerState,
        datum: String,
        startTime: String,
        endTime: String,
        pauseMinutes: Double,
        remoteHours: Double?
    ): OperationResult = importSession(state, datum, startTime, endTime, pauseMinutes, remoteHours, emptySet()).result

    /** How a statement booking was taken over: added, an earlier import corrected, or an own entry confirmed. */
    private enum class ImportKind { ADDED, CORRECTED, CONFIRMED }

    private class SessionImport(val result: OperationResult, val kind: ImportKind, val id: String?)

    /**
     * The statement is the authority for its bookings:
     * - an earlier import of the same session (day, start, end) is corrected in place;
     * - an earlier import (edited by hand or not) that the session overlaps is replaced, e.g. after the time
     *   system corrected a booking; if several overlap, the earliest is replaced;
     * - an entry made by hand with exactly the same times is taken over (confirmed by the statement).
     * An entry made by hand with other times is never replaced: that stays an error to check, naming the entry.
     * Entries in [addedIds] (added by the same import) are never replaced.
     */
    private fun importSession(
        state: TrackerState,
        datum: String,
        startTime: String,
        endTime: String,
        pauseMinutes: Double,
        remoteHours: Double?,
        addedIds: Set<String>,
        allowNonWorkingDay: Boolean = false
    ): SessionImport {
        // the statement says remote work or at work for every booking
        val location = if (remoteHours == null) WorkLocations.REMOTE else if (remoteHours <= 0.005) WorkLocations.OFFICE else null
        val day = state.dailyRecords[datum] ?: emptyList()
        fun overlapping(e: WorkEntry) = TrackerCalculations.checkTimeOverlap(datum, startTime, endTime, listOf(e)) != null
        var kind = ImportKind.CORRECTED
        val same = day.firstOrNull { it.source == SOURCE_PDF_IMPORT && it.startTime == startTime && it.endTime == endTime }
            ?: day.filter { it.source == SOURCE_PDF_IMPORT && it.id !in addedIds && overlapping(it) }.minByOrNull { it.startTime }
            ?: day.firstOrNull { it.source != SOURCE_PDF_IMPORT && it.startTime == startTime && it.endTime == endTime }
                ?.also { kind = ImportKind.CONFIRMED }
        val base = if (same == null) state else state.copy(dailyRecords = state.dailyRecords + (datum to day.filter { it.id != same.id }))
        val result = addEntry(base, datum, startTime, endTime, pauseMinutes, remoteHours, SOURCE_PDF_IMPORT, location, allowNonWorkingDay)
        val next = result.state
        if (next != null) {
            val before = (base.dailyRecords[datum] ?: emptyList()).map { it.id }.toSet()
            val id = next.dailyRecords[datum]?.firstOrNull { it.id !in before }?.id
            return SessionImport(result, if (same == null) ImportKind.ADDED else kind, id)
        }
        // failed: the earlier entry stays (the caller's state is unchanged); an own entry in the way is named
        val overlap = TrackerCalculations.checkTimeOverlap(datum, startTime, endTime, base.dailyRecords[datum] ?: emptyList())
        if (overlap != null && result.error == overlap) {
            val own = day.filter { it.source != SOURCE_PDF_IMPORT && overlapping(it) }
            if (own.isNotEmpty()) {
                val times = own.joinToString(", ") { "${it.startTime}-${it.endTime}" }
                return SessionImport(OperationResult(error = "Eigener Eintrag $times weicht vom Nachweis $startTime-$endTime ab – bitte prüfen"),
                    ImportKind.ADDED, null)
            }
        }
        return SessionImport(OperationResult(error = result.error), ImportKind.ADDED, null)
    }

    /**
     * Imports the bookings and the flextime balance of one statement (see [importSession] for how earlier
     * entries are corrected, replaced or confirmed). With [replaceMonth] (year, month of the statement) the
     * earlier statement entries of that month are dropped first (a second import corrects), except imported
     * entries the user edited: they stay unless a booking of the new statement overlaps them. Own entries with
     * exactly the times of a booking are taken over by it (confirmed). Without [replaceMonth] other overlapping own
     * entries are kept and reported per booking; with [replaceMonth] they reject the whole month (nothing changes).
     */
    fun importStatement(
        state: TrackerState,
        entries: List<ParsedWorkEntry>,
        flexBalance: FlexBalance?,
        replaceMonth: MonthRef? = null,
        details: StatementDetails? = null,
        /** Batch import: bookings on a weekend or holiday are taken over (the user confirmed the warning). */
        allowNonWorkingDays: Boolean = false
    ): StatementImportResult {
        // the statement check only warns: it never stops the import
        val findings = details?.let { StatementCheck.check(it, entries.filter { e -> e.datum.startsWith(it.monthKey + "-") }) } ?: emptyList()
        if (replaceMonth != null) {
            val clashes = monthClashes(state, replaceMonth.year, replaceMonth.month, entries)
            // the whole month is rejected: nothing changes (no entries, no flextime balance)
            if (clashes.isNotEmpty()) return StatementImportResult(state, 0, 0, clashes, rejected = true, findings = findings)
        }
        var s = if (replaceMonth != null) replaceStatementEntries(state, replaceMonth.year, replaceMonth.month, entries) else state
        var imported = 0
        var remote = 0
        var corrected = 0
        var confirmed = 0
        val addedIds = HashSet<String>()
        val errors = ArrayList<String>()
        for (entry in entries) {
            val outcome = importSession(s, entry.datum, entry.startTime, entry.endTime, entry.pauseMinutes,
                if (entry.isRemote) null else 0.0, addedIds, allowNonWorkingDays)
            val next = outcome.result.state
            if (next != null) {
                s = next
                outcome.id?.let { addedIds.add(it) }
                imported++
                if (entry.isRemote) remote++
                when (outcome.kind) {
                    ImportKind.CORRECTED -> corrected++
                    ImportKind.CONFIRMED -> confirmed++
                    ImportKind.ADDED -> {}
                }
            } else {
                errors.add("${entry.datum}: ${outcome.result.error ?: ""}")
            }
        }
        val checked = if (details != null) withStatementCheck(s, details, findings, flexBalance?.keyDate) else s
        return StatementImportResult(withFlexBalance(checked, flexBalance), imported, remote, errors, corrected, confirmed,
            findings = findings)
    }

    /**
     * Imports the months of a batch import (see [StatementBatch]) in the order of their statement period. Each month
     * is checked again against the state as it is at that point (the earlier months of the batch are already in it):
     * an error rejects the month, warnings reject it unless its key ("YYYY-MM") is in [confirmed]. An imported month
     * replaces the earlier statement bookings of that month ([importStatement] with replaceMonth), bookings on a
     * weekend or holiday are taken over, the flextime balance of the newest statement wins (an older one only gets its
     * point in the trend), the statement check is stored per month. The history is not changed. At most
     * [StatementBatch.MAX_MONTHS] months at once.
     */
    fun importBatch(
        state: TrackerState,
        reports: List<BatchReport>,
        confirmed: Set<String>,
        today: kotlinx.datetime.LocalDate
    ): BatchImportResult {
        if (reports.size > StatementBatch.MAX_MONTHS) return BatchImportResult(state, emptyList(), StatementBatch.TOO_MANY_MONTHS)
        var s = state
        val results = ArrayList<BatchMonthResult>()
        for (r in reports.sortedWith(compareBy({ it.year ?: 0 }, { it.month ?: 0 }))) {
            // what was wrong with the file itself (not readable, two files for the month, ...) still holds; the
            // bookings and the state are checked again (an earlier month of this batch may have changed the state)
            val fileErrors = r.errors.filter { it.code != "overlaps_existing" }
            val (sessionErrors, sessionWarnings, _) = StatementBatch.reviewSessions(r.year, r.month, r.entries, today)
            var errors = (fileErrors + sessionErrors).map { it.code }.distinct()
            // (as on the desktop: what only the file showed, e.g. the month read from the file name, was confirmed
            // when the user chose the month)
            var warnings = sessionWarnings
            if (errors.isEmpty()) {
                val (e, w) = StatementBatch.stateIssues(s, r.year!!, r.month!!, r.entries)
                errors = e.map { it.code }.distinct()
                warnings = warnings + w
            }
            if (errors.isNotEmpty()) {
                results.add(BatchMonthResult(r.key, r.filename, false, errors))
                continue
            }
            val warningCodes = warnings.map { it.code }.distinct()
            if (warningCodes.isNotEmpty() && r.key !in confirmed) {
                results.add(BatchMonthResult(r.key, r.filename, false, listOf(StatementBatch.NEEDS_CONFIRMATION) + warningCodes))
                continue
            }
            val year = r.year!!
            val month = r.month!!
            val imported = importStatement(s, r.entries, r.flexBalance, MonthRef(year, month), r.details, allowNonWorkingDays = true)
            if (imported.rejected || imported.errors.isNotEmpty()) {
                // not expected after the checks above; a month is never taken over in part
                results.add(BatchMonthResult(r.key, r.filename, false, listOf("overlaps_existing")))
                continue
            }
            s = imported.state
            results.add(BatchMonthResult(r.key, r.filename, true, warningCodes, getEntriesForMonth(s, year, month).size, imported.findings))
        }
        return BatchImportResult(s, results)
    }

    /**
     * Stores the [findings] of a statement for its month (replacing those of an earlier statement of that month).
     * Acknowledgements stay for findings that are still there; those of fixed findings are dropped.
     */
    fun withStatementCheck(state: TrackerState, details: StatementDetails, findings: List<CheckFinding>, keyDate: String? = null): TrackerState {
        val key = details.monthKey
        val keys = findings.map { it.key }.toSet()
        val kept = state.statementChecks[key]?.acknowledged?.filter { it in keys }?.toSet() ?: emptySet()
        val check = MonthCheck(keyDate ?: details.keyDate, findings, kept)
        return state.copy(statementChecks = state.statementChecks + (key to check))
    }

    /** Marks a finding as checked ("Geprüft"): it stays documented but turns grey. */
    fun acknowledgeFinding(state: TrackerState, date: String, code: String): TrackerState = setAcknowledged(state, date, code, true)

    /** Takes back [acknowledgeFinding]. */
    fun unacknowledgeFinding(state: TrackerState, date: String, code: String): TrackerState = setAcknowledged(state, date, code, false)

    private fun setAcknowledged(state: TrackerState, date: String, code: String, on: Boolean): TrackerState {
        if (date.length < 7) return state
        val key = date.substring(0, 7)
        val check = state.statementChecks[key] ?: return state
        val findingKey = "$date|$code"
        if (check.findings.none { it.key == findingKey }) return state
        val ack = if (on) check.acknowledged + findingKey else check.acknowledged - findingKey
        return state.copy(statementChecks = state.statementChecks + (key to check.copy(acknowledged = ack)))
    }

    /** The findings of all statement months, oldest day first. */
    fun allFindings(state: TrackerState): List<CheckFinding> =
        state.statementChecks.values.flatMap { it.findings }.sortedBy { it.date }

    /** Findings not yet marked as checked for the month [year]-[month]. */
    fun openFindings(state: TrackerState, year: Int, month: Int): List<CheckFinding> =
        state.statementChecks["$year-${month.toString().padStart(2, '0')}"]?.open ?: emptyList()

    /**
     * Adding or editing an entry on a day flagged red because bookings are missing marks those findings as checked
     * (the user fixed the day by hand).
     */
    private fun acknowledgeFixedDay(state: TrackerState, datum: String): TrackerState {
        if (datum.length < 7) return state
        val key = datum.substring(0, 7)
        val check = state.statementChecks[key] ?: return state
        val fixed = check.findings.filter { it.date == datum && it.code in StatementCheck.FIXED_BY_EDIT }.map { it.key }
        if (fixed.isEmpty() || check.acknowledged.containsAll(fixed)) return state
        return state.copy(statementChecks = state.statementChecks + (key to check.copy(acknowledged = check.acknowledged + fixed)))
    }

    /**
     * Own entries (not from a statement) of the month that a booking of the statement overlaps without having
     * exactly its times: one error per day. Own entries with exactly the times of a booking are confirmed by it,
     * not a clash; own entries on days without a booking stay untouched.
     */
    private fun monthClashes(state: TrackerState, year: Int, month: Int, incoming: List<ParsedWorkEntry>): List<String> {
        val prefix = "$year-${month.toString().padStart(2, '0')}-"
        val sessionsByDay = incoming.groupBy { it.datum }
        val errors = ArrayList<String>()
        for (datum in state.dailyRecords.keys.filter { it.startsWith(prefix) }.sorted()) {
            val sessions = sessionsByDay[datum] ?: continue
            val own = state.dailyRecords.getValue(datum).filter { e ->
                e.source != SOURCE_PDF_IMPORT && sessions.none { it.startTime == e.startTime && it.endTime == e.endTime }
            }
            val clashing = own.filter { e -> sessions.any { TrackerCalculations.checkTimeOverlap(datum, it.startTime, it.endTime, listOf(e)) != null } }
            if (clashing.isEmpty()) continue
            val booked = sessions.filter { s -> clashing.any { TrackerCalculations.checkTimeOverlap(datum, s.startTime, s.endTime, listOf(it)) != null } }
            errors.add("$datum: Eigener Eintrag ${clashing.joinToString(", ") { "${it.startTime}-${it.endTime}" }} weicht vom Nachweis " +
                "${booked.joinToString(", ") { "${it.startTime}-${it.endTime}" }} ab – Monat nicht übernommen, bitte prüfen")
        }
        return errors
    }

    private fun replaceStatementEntries(state: TrackerState, year: Int, month: Int, incoming: List<ParsedWorkEntry>): TrackerState {
        val prefix = "$year-${month.toString().padStart(2, '0')}-"
        val newByDay = incoming.groupBy { it.datum }
        val records = state.dailyRecords.toMutableMap()
        for (datum in records.keys.filter { it.startsWith(prefix) }) {
            val sessions = newByDay[datum] ?: emptyList()
            val kept = records.getValue(datum).filter { e ->
                val replaced = e.source == SOURCE_PDF_IMPORT && (!e.edited || sessions.any {
                    TrackerCalculations.checkTimeOverlap(datum, e.startTime, e.endTime,
                        listOf(WorkEntry("", datum, it.startTime, it.endTime, 0.0, 0.0, 0.0))) != null
                })
                !replaced
            }
            if (kept.isEmpty()) records.remove(datum) else records[datum] = kept
        }
        return recalculateMonthlyTotals(state.copy(dailyRecords = records))
    }

    private fun addEntry(
        state: TrackerState,
        datum: String,
        startTime: String,
        endTime: String,
        pauseMinutes: Double,
        remoteHours: Double?,
        source: String?,
        location: String? = null,
        allowNonWorkingDay: Boolean = false
    ): OperationResult {
        // stored canonically (release 1.3.2): "08:05:00" is kept as "08:05", times with seconds as "HH:MM:SS"
        @Suppress("NAME_SHADOWING") val startTime = TrackerCalculations.canonicalTime(startTime)
        @Suppress("NAME_SHADOWING") val endTime = TrackerCalculations.canonicalTime(endTime)
        // Validate date (a batch import takes over weekend and holiday bookings after the user confirmed them)
        val validation = TrackerCalculations.isValidWorkingDay(datum)
        val anyDayOk = allowNonWorkingDay && try { kotlinx.datetime.LocalDate.parse(datum).toString() == datum } catch (e: Exception) { false }
        if (!validation.isValid && !anyDayOk) {
            return OperationResult(error = validation.errorMessage)
        }

        validateEntryInput(startTime, endTime, pauseMinutes, remoteHours, location)?.let {
            return OperationResult(error = it)
        }

        // Check overlap
        val existingEntries = state.dailyRecords[datum] ?: emptyList()
        val overlapError = TrackerCalculations.checkTimeOverlap(datum, startTime, endTime, existingEntries)
        if (overlapError != null) {
            return OperationResult(error = overlapError)
        }

        // Calculate hours
        val timeResult = TrackerCalculations.calculateNetHours(startTime, endTime, pauseMinutes)
        if (timeResult.netHours < 0) {
            return OperationResult(error = "Ungültige Zeitangabe!")
        }

        val (resolved, remoteError) = remoteFor(location, remoteHours, timeResult.netHours)
        if (resolved == null) return OperationResult(error = remoteError)
        val (actualRemoteHours, actualLocation) = resolved

        // Create entry
        val entryId = "$datum|$startTime|$endTime|${Clock.System.now().toEpochMilliseconds()}"
        val newEntry = WorkEntry(
            id = entryId,
            datum = datum,
            startTime = startTime,
            endTime = endTime,
            pauseMinutes = pauseMinutes,
            remoteStundenHeute = actualRemoteHours,
            totalStundenHeute = timeResult.netHours,
            pauseWarning = if (source == SOURCE_PDF_IMPORT) null else timeResult.pauseWarning,
            source = source,
            location = actualLocation
        )

        // Update state
        val updatedRecords = state.dailyRecords.toMutableMap()
        val dayEntries = (updatedRecords[datum] ?: emptyList()).toMutableList()
        dayEntries.add(newEntry)
        updatedRecords[datum] = dayEntries

        val newState = recalculateMonthlyTotals(state.copy(dailyRecords = updatedRecords))
        return OperationResult(state = newState)
    }

    /**
     * Deletes every daily entry. Without its entries the flextime monitor has nothing to stand on: the statement
     * balance and the free days are dropped as well (it starts again with the next statement); the month-end balances
     * of earlier statements stay in the flextime trend.
     */
    fun deleteAllEntries(state: TrackerState): TrackerState =
        recalculateMonthlyTotals(FlexMonitor.reset(state.copy(dailyRecords = emptyMap(), statementChecks = emptyMap())))

    fun deleteEntry(state: TrackerState, entryId: String): TrackerState {
        val updatedRecords = state.dailyRecords.toMutableMap()

        for ((datum, entries) in updatedRecords) {
            val filteredEntries = entries.filter { it.id != entryId }
            if (filteredEntries.size != entries.size) {
                if (filteredEntries.isEmpty()) {
                    updatedRecords.remove(datum)
                } else {
                    updatedRecords[datum] = filteredEntries
                }
                break
            }
        }

        return recalculateMonthlyTotals(state.copy(dailyRecords = updatedRecords))
    }

    fun recalculateMonthlyTotals(state: TrackerState): TrackerState {
        val monthNum = MonthNames.getMonthNumber(state.aktuellerMonat)
        val (remoteSeconds, workSeconds) = monthSeconds(state.dailyRecords, state.aktuellesJahr, monthNum)

        val sollSeconds = TrackerCalculations.sollSecondsMonth(state.aktuellesJahr, monthNum, state.sollStundenProTag)

        val updatedMonthData = state.currentMonthData.copy(
            sollStundenGesamt = TimeExact.hours(sollSeconds),
            maxRemoteStunden = maxRemoteHours(sollSeconds, state.individuelleQuoteProzent),
            istRemoteStundenLaufend = TimeExact.hours(remoteSeconds),
            istArbeitszeitLaufend = TimeExact.hours(workSeconds),
            tatsaechlicheRemoteQuote = TimeExact.percent(remoteSeconds, sollSeconds),
            individuelleQuote = state.individuelleQuoteProzent
        )

        return state.copy(currentMonthData = updatedMonthData)
    }

    /** True when [year]/[monthNum] has at least one entry in the daily records. */
    fun monthHasEntries(state: TrackerState, year: Int, monthNum: Int): Boolean =
        state.dailyRecords.any { (datum, entries) ->
            val parts = datum.split("-")
            entries.isNotEmpty() && parts.size == 3 &&
                parts[0].toIntOrNull() == year && parts[1].toIntOrNull() == monthNum
        }

    /** The history without duplicates (last one wins per month and year), always sorted by year and month. */
    fun normalizeHistory(history: List<MonthData>): List<MonthData> =
        history.associateBy { it.jahr to it.monat }.values
            .sortedWith(compareBy({ it.jahr }, { MonthNames.getMonthNumber(it.monat) }))

    /**
     * Puts a closed month into the history: a month that is already there is never added twice (its
     * snapshot is updated only when entries exist), a month without entries is never added, and the
     * result is sorted no matter in which order the months were closed.
     */
    private fun mergeIntoHistory(history: List<MonthData>, month: MonthData, hasEntries: Boolean): List<MonthData> {
        val exists = history.any { it.jahr == month.jahr && it.monat == month.monat }
        val merged = when {
            exists && hasEntries -> history.map { if (it.jahr == month.jahr && it.monat == month.monat) month else it }
            exists || !hasEntries -> history
            else -> history + month
        }
        return normalizeHistory(merged)
    }

    fun closeMonth(state: TrackerState): Pair<TrackerState, String?> {
        val monthNum = MonthNames.getMonthNumber(state.aktuellerMonat)

        val nextMonth: String
        val nextYear: Int
        if (monthNum == 12) {
            nextMonth = "Januar"
            nextYear = state.aktuellesJahr + 1
        } else {
            nextMonth = MonthNames.getMonthName(monthNum + 1)
            nextYear = state.aktuellesJahr
        }

        val completedMonth = state.currentMonthData.copy(
            quartal = TrackerCalculations.getQuartalForMonth(state.aktuellerMonat, state.aktuellesJahr)
        )

        val hasEntries = monthHasEntries(state, state.aktuellesJahr, monthNum)
        val updatedHistory = mergeIntoHistory(state.monatlicheHistorie, completedMonth, hasEntries)

        var intermediateState = state.copy(monatlicheHistorie = updatedHistory)

        // Check quarterly adjustment (only when this month is newly in the history: closing a month again,
        // which merely refreshes its snapshot, must not adjust the quote a second time)
        val wasInHistory = state.monatlicheHistorie.any { it.jahr == completedMonth.jahr && it.monat == completedMonth.monat }
        var quarterMessage: String? = null
        if (!wasInHistory && updatedHistory != state.monatlicheHistorie) {
            val (adjustedState, msg) = checkQuarterlyAdjustment(intermediateState, monthNum, state.aktuellesJahr)
            intermediateState = adjustedState
            quarterMessage = msg
        }

        val nextMonthNum = MonthNames.getMonthNumber(nextMonth)
        val sollSeconds = TrackerCalculations.sollSecondsMonth(nextYear, nextMonthNum, intermediateState.sollStundenProTag)
        val sollGesamt = TimeExact.hours(sollSeconds)
        val maxRemote = maxRemoteHours(sollSeconds, intermediateState.individuelleQuoteProzent)

        val newMonthData = MonthData(
            monat = nextMonth,
            jahr = nextYear,
            individuelleQuote = intermediateState.individuelleQuoteProzent,
            sollStundenGesamt = sollGesamt,
            maxRemoteStunden = maxRemote,
            istRemoteStundenLaufend = 0.0,
            istArbeitszeitLaufend = 0.0
        )

        val finalState = intermediateState.copy(
            aktuellerMonat = nextMonth,
            aktuellesJahr = nextYear,
            currentMonthData = newMonthData,
            currentQuartal = TrackerCalculations.getQuartalForMonth(nextMonth, nextYear),
            monatlicheHistorie = intermediateState.monatlicheHistorie
        )

        return Pair(finalState, quarterMessage)
    }

    fun clearAllHistory(state: TrackerState): TrackerState {
        val currentDate = TrackerCalculations.getCurrentDate()
        val currentMonth = MonthNames.getMonthName(currentDate.monthNumber)
        val currentYear = currentDate.year

        val sollSeconds = TrackerCalculations.sollSecondsMonth(currentYear, currentDate.monthNumber, 8.0)
        val sollGesamt = TimeExact.hours(sollSeconds)
        val maxRemote = maxRemoteHours(sollSeconds, 40.0)

        return TrackerState(
            aktuellerMonat = currentMonth,
            aktuellesJahr = currentYear,
            currentMonthData = MonthData(
                monat = currentMonth,
                jahr = currentYear,
                individuelleQuote = 40.0,
                sollStundenGesamt = sollGesamt,
                maxRemoteStunden = maxRemote,
                istRemoteStundenLaufend = 0.0,
                istArbeitszeitLaufend = 0.0
            ),
            currentQuartal = TrackerCalculations.getQuartalForMonth(currentMonth, currentYear),
            dailyRecords = emptyMap(),
            monatlicheHistorie = emptyList(),
            individuelleQuoteProzent = 40.0,
            sollStundenProTag = 8.0
        )
    }

    /**
     * Get all unique months from daily records
     * Returns list of Pair(year, monthNumber) sorted chronologically
     */
    fun getMonthsFromEntries(state: TrackerState): List<Pair<Int, Int>> {
        val months = mutableSetOf<Pair<Int, Int>>()

        for (datum in state.dailyRecords.keys) {
            try {
                val parts = datum.split("-")
                if (parts.size == 3) {
                    val year = parts[0].toIntOrNull() ?: continue
                    val month = parts[1].toIntOrNull() ?: continue
                    months.add(Pair(year, month))
                }
            } catch (e: Exception) {
                continue
            }
        }

        return months.sortedWith(compareBy({ it.first }, { it.second }))
    }

    /**
     * Calculate MonthData for a specific month from entries
     */
    fun calculateMonthData(state: TrackerState, year: Int, monthNum: Int): MonthData {
        val (remoteSeconds, workSeconds) = monthSeconds(state.dailyRecords, year, monthNum)

        val monthName = MonthNames.getMonthName(monthNum)
        val sollSeconds = TrackerCalculations.sollSecondsMonth(year, monthNum, state.sollStundenProTag)

        return MonthData(
            monat = monthName,
            jahr = year,
            individuelleQuote = state.individuelleQuoteProzent,
            sollStundenGesamt = TimeExact.hours(sollSeconds),
            maxRemoteStunden = maxRemoteHours(sollSeconds, state.individuelleQuoteProzent),
            istRemoteStundenLaufend = TimeExact.hours(remoteSeconds),
            istArbeitszeitLaufend = TimeExact.hours(workSeconds),
            tatsaechlicheRemoteQuote = TimeExact.percent(remoteSeconds, sollSeconds),
            quartal = TrackerCalculations.getQuartalForMonth(monthName, year)
        )
    }

    /**
     * Close a specific month and move its entries to history
     */
    fun closeSpecificMonth(state: TrackerState, year: Int, monthNum: Int): Pair<TrackerState, String?> {
        if (!monthHasEntries(state, year, monthNum) &&
            state.monatlicheHistorie.none { it.monat == MonthNames.getMonthName(monthNum) && it.jahr == year }
        ) return Pair(state, null)
        // the month's entries leave: keep what they added to the flextime balance first, so it does not jump
        return closeMonthEntries(FlexMonitor.foldMonth(state, year, monthNum).first, year, monthNum)
    }

    private fun closeMonthEntries(state: TrackerState, year: Int, monthNum: Int): Pair<TrackerState, String?> {
        val monthName = MonthNames.getMonthName(monthNum)

        // Calculate month data for this specific month
        val monthData = calculateMonthData(state, year, monthNum)

        val hasEntries = monthHasEntries(state, year, monthNum)
        val alreadyInHistory = state.monatlicheHistorie.any {
            it.monat == monthName && it.jahr == year
        }

        // Nothing to close: no entries and not in the history yet -> never add an empty month
        if (!hasEntries && !alreadyInHistory) return Pair(state, null)

        if (alreadyInHistory) {
            // Never add the month twice: update its snapshot when entries exist, remove the entries
            val updatedRecords = state.dailyRecords.filterKeys { datum ->
                val parts = datum.split("-")
                !(parts.size == 3 && parts[0].toIntOrNull() == year && parts[1].toIntOrNull() == monthNum)
            }
            return Pair(
                state.copy(
                    dailyRecords = updatedRecords,
                    monatlicheHistorie = mergeIntoHistory(state.monatlicheHistorie, monthData, hasEntries)
                ),
                null
            )
        }

        // Add to history (sorted by year and month)
        val updatedHistory = state.monatlicheHistorie + monthData

        // Remove entries for this month from dailyRecords
        val updatedRecords = state.dailyRecords.toMutableMap()
        val keysToRemove = mutableListOf<String>()

        for (datum in updatedRecords.keys) {
            val parts = datum.split("-")
            if (parts.size == 3) {
                val entryYear = parts[0].toIntOrNull() ?: continue
                val entryMonth = parts[1].toIntOrNull() ?: continue
                if (entryYear == year && entryMonth == monthNum) {
                    keysToRemove.add(datum)
                }
            }
        }

        keysToRemove.forEach { updatedRecords.remove(it) }

        val sortedHistory = normalizeHistory(updatedHistory)

        // Update current month view to remaining entries or system date
        val remainingMonths = getMonthsFromEntries(state.copy(dailyRecords = updatedRecords))

        val (newMonth, newYear) = if (remainingMonths.isNotEmpty()) {
            val latest = remainingMonths.last()
            Pair(MonthNames.getMonthName(latest.second), latest.first)
        } else {
            val currentDate = TrackerCalculations.getCurrentDate()
            Pair(MonthNames.getMonthName(currentDate.monthNumber), currentDate.year)
        }

        val newMonthNum = MonthNames.getMonthNumber(newMonth)
        val sollSeconds = TrackerCalculations.sollSecondsMonth(newYear, newMonthNum, state.sollStundenProTag)

        // Recalculate for new current month
        val (remoteSeconds, workSeconds) = monthSeconds(updatedRecords, newYear, newMonthNum)

        val newMonthData = MonthData(
            monat = newMonth,
            jahr = newYear,
            individuelleQuote = state.individuelleQuoteProzent,
            sollStundenGesamt = TimeExact.hours(sollSeconds),
            maxRemoteStunden = maxRemoteHours(sollSeconds, state.individuelleQuoteProzent),
            istRemoteStundenLaufend = TimeExact.hours(remoteSeconds),
            istArbeitszeitLaufend = TimeExact.hours(workSeconds)
        )

        var resultState = state.copy(
            aktuellerMonat = newMonth,
            aktuellesJahr = newYear,
            currentMonthData = newMonthData,
            currentQuartal = TrackerCalculations.getQuartalForMonth(newMonth, newYear),
            dailyRecords = updatedRecords,
            monatlicheHistorie = sortedHistory
        )

        // Check quarterly adjustment
        val (adjustedState, quarterMessage) = checkQuarterlyAdjustment(resultState, monthNum, year)
        return Pair(adjustedState, quarterMessage)
    }

    /**
     * Get entries for a specific month
     */
    fun getEntriesForMonth(state: TrackerState, year: Int, monthNum: Int): List<WorkEntry> {
        val entries = mutableListOf<WorkEntry>()

        for ((datum, dayEntries) in state.dailyRecords) {
            val parts = datum.split("-")
            if (parts.size == 3) {
                val entryYear = parts[0].toIntOrNull() ?: continue
                val entryMonth = parts[1].toIntOrNull() ?: continue
                if (entryYear == year && entryMonth == monthNum) {
                    entries.addAll(dayEntries)
                }
            }
        }

        return entries.sortedBy { it.datum }
    }

    /**
     * Switch current view to a specific month (from entries)
     */
    fun switchToMonth(state: TrackerState, year: Int, monthNum: Int): TrackerState {
        val monthName = MonthNames.getMonthName(monthNum)
        val monthData = calculateMonthData(state, year, monthNum)

        return state.copy(
            aktuellerMonat = monthName,
            aktuellesJahr = year,
            currentMonthData = monthData,
            currentQuartal = TrackerCalculations.getQuartalForMonth(monthName, year)
        )
    }

    // Feature: CSV Export
    fun generateCsv(state: TrackerState, year: Int, monthNum: Int): String {
        val entries = getEntriesForMonth(state, year, monthNum)
        val sb = StringBuilder()
        sb.appendLine("Datum,Start,Ende,Pause (min),Remote (h),Gesamt (h)")
        for (entry in entries.sortedBy { it.datum }) {
            // hours rounded to 2 decimals for the reader, decided on the exact seconds (TimeExact), always written
            // with two decimals and a decimal point ("8.00", "4.26", "0.00"), like the desktop CSV
            val remote = IndustrialTime.centiText(TimeExact.centiHours(TimeExact.entryRemoteSeconds(entry)), decimalComma = false)
            val total = IndustrialTime.centiText(TimeExact.centiHours(TimeExact.entryNetSeconds(entry)), decimalComma = false)
            // break: whole minutes as before ("30"), with seconds as "M:SS" ("30:20"), like the desktop CSV
            sb.appendLine("${entry.datum},${entry.startTime},${entry.endTime},${IndustrialTime.pauseFieldText(entry.pauseMinutes)},$remote,$total")
        }
        return sb.toString()
    }

    // Feature: Serialize state to JSON for backup
    fun serializeState(state: TrackerState): String {
        return json.encodeToString(state)
    }

    // Feature: Deserialize state from JSON for restore
    fun deserializeState(jsonString: String): TrackerState? {
        return try {
            json.decodeFromString<TrackerState>(jsonString)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Restore from a user-chosen backup: parses, validates every field and recalculates the
     * derived month totals. Never returns a half-valid state.
     */
    fun restoreState(jsonString: String): OperationResult {
        val parsed = deserializeState(jsonString) ?: return OperationResult(error = "Ungültige Backup-Datei")
        validateState(parsed)?.let { return OperationResult(error = it) }
        val monthName = parsed.aktuellerMonat
        val normalized = parsed.copy(
            monatlicheHistorie = normalizeHistory(parsed.monatlicheHistorie),
            currentMonthData = parsed.currentMonthData.copy(monat = monthName, jahr = parsed.aktuellesJahr),
            currentQuartal = TrackerCalculations.getQuartalForMonth(monthName, parsed.aktuellesJahr),
            gleitzeitSaldo = null,
            gleitzeitVerlauf = Flextime.normalize(parsed.gleitzeitVerlauf),   // damaged entries are dropped, older backups have none
            flexFreeDays = FlexMonitor.freeDays(parsed).entries.sortedBy { it.key }.associate { it.key.toString() to it.value }
        )
        // The flextime balance is not covered by validateState: drop implausible figures and period data
        // (key date, credited and carried hours of the monitor are kept)
        val saldo = cleanFlexBalance(parsed.gleitzeitSaldo?.let {
            val periodOk = it.month in 1..12 && it.year in 2000..2100
            it.copy(year = if (periodOk) it.year else null, month = if (periodOk) it.month else null)
        })
        val withSaldo = if (saldo != null) Flextime.record(normalized.copy(gleitzeitSaldo = saldo), saldo) else normalized
        return OperationResult(state = recalculateMonthlyTotals(withSaldo))
    }

    private fun validateState(s: TrackerState): String? {
        val years = 2000..2100
        if (s.aktuellerMonat !in MonthNames.german) return "Ungültiger Monat: ${s.aktuellerMonat}"
        if (s.aktuellesJahr !in years) return "Ungültiges Jahr: ${s.aktuellesJahr}"
        if (!s.individuelleQuoteProzent.isFinite() || s.individuelleQuoteProzent !in 40.0..60.0) return "Ungültige Quote"
        if (!s.sollStundenProTag.isFinite() || s.sollStundenProTag !in 1.0..10.0) return "Ungültige Soll-Stunden"
        if (s.language != "de" && s.language != "en") return "Ungültige Sprache"
        for ((key, entries) in s.dailyRecords) {
            val date = try { kotlinx.datetime.LocalDate.parse(key) } catch (e: Exception) { null }
                ?: return "Ungültiges Datum: $key"
            if (date.year !in years) return "Ungültiges Datum: $key"
            for (e in entries) {
                if (e.id.isBlank() || e.datum != key) return "Ungültiger Eintrag am $key"
                if (!TrackerCalculations.isValidTime(e.startTime) || !TrackerCalculations.isValidTime(e.endTime)) {
                    return "Ungültige Zeit am $key"
                }
                val numbers = listOf(e.pauseMinutes, e.remoteStundenHeute, e.totalStundenHeute)
                if (numbers.any { !it.isFinite() || it < 0 }) return "Ungültige Stunden am $key"
            }
        }
        for (m in s.monatlicheHistorie + s.currentMonthData) {
            if (m.monat !in MonthNames.german || m.jahr !in years) return "Ungültiger Historieneintrag"
            val numbers = listOf(
                m.individuelleQuote, m.sollStundenGesamt, m.maxRemoteStunden,
                m.istRemoteStundenLaufend, m.istArbeitszeitLaufend, m.tatsaechlicheRemoteQuote
            )
            if (numbers.any { !it.isFinite() || it < 0 }) return "Ungültiger Historieneintrag"
        }
        return null
    }

    // Feature 1: Edit/Update Entry
    fun updateEntry(
        state: TrackerState,
        entryId: String,
        datum: String,
        startTime: String,
        endTime: String,
        pauseMinutes: Double,
        remoteHours: Double?,
        location: String? = null
    ): OperationResult {
        // stored canonically (release 1.3.2): "08:05:00" is kept as "08:05", times with seconds as "HH:MM:SS"
        @Suppress("NAME_SHADOWING") val startTime = TrackerCalculations.canonicalTime(startTime)
        @Suppress("NAME_SHADOWING") val endTime = TrackerCalculations.canonicalTime(endTime)
        // Validate date
        val validation = TrackerCalculations.isValidWorkingDay(datum)
        if (!validation.isValid) {
            return OperationResult(error = validation.errorMessage)
        }

        validateEntryInput(startTime, endTime, pauseMinutes, remoteHours, location)?.let {
            return OperationResult(error = it)
        }

        // Check overlap excluding self
        val existingEntries = state.dailyRecords[datum] ?: emptyList()
        val overlapError = TrackerCalculations.checkTimeOverlap(datum, startTime, endTime, existingEntries, excludeId = entryId)
        if (overlapError != null) {
            return OperationResult(error = overlapError)
        }

        // Calculate hours
        val timeResult = TrackerCalculations.calculateNetHours(startTime, endTime, pauseMinutes)
        if (timeResult.netHours < 0) {
            return OperationResult(error = "Ungültige Zeitangabe!")
        }

        val (resolved, remoteError) = remoteFor(location, remoteHours, timeResult.netHours)
        if (resolved == null) return OperationResult(error = remoteError)
        val (actualRemoteHours, actualLocation) = resolved
        val old = state.dailyRecords.values.firstNotNullOfOrNull { list -> list.firstOrNull { it.id == entryId } }

        // Remove old entry
        val updatedRecords = state.dailyRecords.toMutableMap()
        for ((d, entries) in updatedRecords) {
            val filtered = entries.filter { it.id != entryId }
            if (filtered.size != entries.size) {
                if (filtered.isEmpty()) {
                    updatedRecords.remove(d)
                } else {
                    updatedRecords[d] = filtered
                }
                break
            }
        }

        // Create new entry with SAME entryId
        val newEntry = WorkEntry(
            id = entryId,
            datum = datum,
            startTime = startTime,
            endTime = endTime,
            pauseMinutes = pauseMinutes,
            remoteStundenHeute = actualRemoteHours,
            totalStundenHeute = timeResult.netHours,
            pauseWarning = timeResult.pauseWarning,
            // an edited import stays an import (a later statement for that day can still correct it)
            source = old?.source,
            location = actualLocation,
            edited = old?.source != null
        )

        val dayEntries = (updatedRecords[datum] ?: emptyList()).toMutableList()
        dayEntries.add(newEntry)
        updatedRecords[datum] = dayEntries

        val newState = recalculateMonthlyTotals(state.copy(dailyRecords = updatedRecords))
        return OperationResult(state = acknowledgeFixedDay(newState, datum))
    }

    // Feature 2: Update Settings
    fun updateSettings(state: TrackerState, newQuote: Double, newSollStunden: Double): OperationResult {
        if (!newQuote.isFinite() || newQuote < 40.0 || newQuote > 60.0) return OperationResult(error = "Quote must be 40-60%")
        if (!newSollStunden.isFinite() || newSollStunden < 1.0 || newSollStunden > 10.0) return OperationResult(error = "Hours must be 1-10")
        val updated = state.copy(individuelleQuoteProzent = newQuote, sollStundenProTag = newSollStunden)
        return OperationResult(state = recalculateMonthlyTotals(updated))
    }

    // Feature 3: Quarterly auto-adjustment helper
    private fun checkQuarterlyAdjustment(state: TrackerState, monthNum: Int, year: Int): Pair<TrackerState, String?> {
        // Quarter-end months: 3 (März/Q1), 6 (Juni/Q2), 9 (September/Q3), 12 (Dezember/Q4)
        val quarterEndMonths = setOf(3, 6, 9, 12)
        if (monthNum !in quarterEndMonths) return Pair(state, null)

        val quarterStartMonth = monthNum - 2
        val quarterMonths = (quarterStartMonth..monthNum).map { it }

        // Collect history entries for this quarter
        val quarterHistory = state.monatlicheHistorie.filter { h ->
            h.jahr == year && MonthNames.getMonthNumber(h.monat) in quarterMonths
        }

        if (quarterHistory.size < 3) return Pair(state, null)

        // summed in whole seconds (a quarter exactly at its limit is not over it, Double sums could say so) and decided
        // at statement resolution like the final report: over only when the sum, shown with two decimals, is above
        val totalRemote = TimeExact.sumSeconds(quarterHistory.map { it.istRemoteStundenLaufend })
        val totalMaxAllowed = TimeExact.sumSeconds(quarterHistory.map { it.maxRemoteStunden })

        var newQuote = state.individuelleQuoteProzent
        val adjustMessage: String

        if (TimeExact.centiAbove(totalRemote, totalMaxAllowed)) {
            newQuote = (newQuote - 10.0).coerceAtLeast(40.0)
            adjustMessage = "Quartal abgeschlossen. Remote über Quote! Neue Quote: ${newQuote.toInt()}%"
        } else {
            newQuote = (newQuote + 10.0).coerceAtMost(60.0)
            adjustMessage = "Quartal abgeschlossen. Neue Quote: ${newQuote.toInt()}%"
        }

        if (newQuote != state.individuelleQuoteProzent) {
            val updatedState = recalculateMonthlyTotals(state.copy(individuelleQuoteProzent = newQuote))
            return Pair(updatedState, adjustMessage)
        }

        return Pair(state, adjustMessage)
    }
}

/**
 * Outcome of [TrackerRepository.importStatement]: the new state, the bookings taken over (of them remote, of them
 * correcting an earlier import, of them confirming an own entry with the same times) and errors per booking.
 * Newly added bookings are [imported] - [corrected] - [confirmed].
 */
data class StatementImportResult(
    val state: TrackerState,
    val imported: Int,
    val remote: Int,
    val errors: List<String>,
    val corrected: Int = 0,
    val confirmed: Int = 0,
    /** The month was not taken over (own entries clash with its bookings): [state] is unchanged, [errors] name the days. */
    val rejected: Boolean = false,
    /** What the statement check found in the statement (only a warning, the import is never blocked by it). */
    val findings: List<CheckFinding> = emptyList()
) {
    val added: Int get() = imported - corrected - confirmed
}
