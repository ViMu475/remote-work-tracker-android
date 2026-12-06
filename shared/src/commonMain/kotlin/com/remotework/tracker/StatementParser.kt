package com.remotework.tracker

import kotlinx.serialization.Serializable

data class ParsedWorkEntry(
    val datum: String,
    val startTime: String,
    val endTime: String,
    val pauseMinutes: Double,
    val remoteHours: Double?,
    val isRemote: Boolean = false
)

/**
 * Flextime balance (hours) printed in the summary of a statement. Positive = credit.
 * [year]/[month] name the statement period the figures belong to.
 * [keyDate] (ISO) is the last day the time system evaluated, [credited] the hours it credited per day (ISO date ->
 * hours, the "Skel. Time" column). [carried]/[carriedUntil] hold what closed months added after the statement
 * (see [FlexMonitor.foldMonth]); a new statement drops them.
 */
@Serializable
data class FlexBalance(
    val previous: Double? = null,
    val current: Double? = null,
    val total: Double? = null,
    val year: Int? = null,
    val month: Int? = null,
    val keyDate: String? = null,
    val credited: Map<String, Double> = emptyMap(),
    val carried: Double? = null,
    val carriedUntil: String? = null
)

/** A booking with only one time: [start] without end ("clock-out missing") or [end] without start. */
@Serializable
data class IncompleteBooking(val start: String? = null, val end: String? = null)

/**
 * What the statement says about one day (one day line plus its continuation lines).
 * [plannedHours] = "Plnd" (target), [creditedHours] = "Skel." (credited), [recordedHours] = sum of the "Hrs" column of
 * the booking lines (null without booking lines). [absences] are the non-booking types of the day (Leave, Flexitime
 * Compensation, holidays, ...), [incomplete] the bookings with only one time, [unreadLines] booking lines that could
 * not be read at all.
 */
data class DayInfo(
    val date: String,
    val plannedHours: Double = 0.0,
    val creditedHours: Double? = null,
    val recordedHours: Double? = null,
    val absences: List<String> = emptyList(),
    val incomplete: List<IncompleteBooking> = emptyList(),
    val unreadLines: Int = 0
)

/** One line of the "Messages" section of a statement ("Clock-out cannot be delimited", ...). [date] is ISO. */
data class StatementMessage(val date: String, val text: String)

/** Everything the statement check needs: the days and the messages of one statement month. */
data class StatementDetails(
    val year: Int,
    val month: Int,
    val days: List<DayInfo>,
    val messages: List<StatementMessage>,
    val keyDate: String? = null
) {
    /** "YYYY-MM" of the statement month. */
    val monthKey: String get() = "$year-${month.toString().padStart(2, '0')}"
}

// Pure text parsing of SAP time statements (no Android dependencies, unit-testable)
object SapTimeStatementParser {
    private val dateRangePatternEn = Regex("""from\s+\d{2}\.(\d{2})\.(\d{4})\s+to""", RegexOption.IGNORE_CASE)
    private val dateRangePatternDe = Regex("""vom\s+\d{2}\.(\d{2})\.(\d{4})\s+bis""", RegexOption.IGNORE_CASE)

    // Fallback: a plausible YYYYMMDD (e.g. from a file name in the text). The old "any 8 digits" pattern
    // also matched personnel numbers and invented a month and year from them.
    private val filenamePattern = Regex("""(?<!\d)(20\d{2})(0[1-9]|1[0-2])(0[1-9]|[12]\d|3[01])(?!\d)""")

    // English: "01 MO|TU|WE|TH|FR|SA|SU", German: "01 MO|DI|MI|DO|FR|SA|SO"
    private val dayPattern = Regex("""^(\d{2})\s+(MO|TU|WE|TH|FR|SA|SU|DI|MI|DO|SO)""", RegexOption.IGNORE_CASE)
    private val bookingLabel = Regex("""time\s+postings?|zeitbuchung""", RegexOption.IGNORE_CASE)

    private const val NUM = """(\d{1,3}(?:\.\d{3})*,\d{2}|\d+,\d{2})(-)?"""
    private val flexPrevious = Regex("""(?:GLZ-Saldo\s+Vorperiode|Flex\.?\s*Bal\.?\s*Prev\.?\s*Period)\s+$NUM""", RegexOption.IGNORE_CASE)
    private val flexCurrent = Regex("""(?:GLZ-Saldo\s+akt\.?\s*Periode|Flextime\s+Bal\.?\s*Curr\.?\s*Period)\s*$NUM""", RegexOption.IGNORE_CASE)
    private val flexTotal = Regex("""(?:GLZ-Saldo\s+Gesamt|Flextime\s+Balance\s+Total)\s+$NUM""", RegexOption.IGNORE_CASE)

    private fun flexValue(regex: Regex, text: String): Double? {
        val m = regex.find(text) ?: return null   // first match only: the labels repeat in the overtime table
        val value = m.groupValues[1].replace(".", "").replace(",", ".").toDouble()
        return if (m.groupValues[2].isNotEmpty()) -value else value
    }

    /**
     * Flextime balance of the statement, or null when the text has none. A trailing minus means negative.
     * It also carries the key date of the statement and the hours credited per day.
     */
    fun parseFlexBalance(text: String): FlexBalance? {
        val previous = flexValue(flexPrevious, text)
        val current = flexValue(flexCurrent, text)
        val total = flexValue(flexTotal, text)
        if (previous == null && current == null && total == null) return null
        val range = dateRangePatternEn.find(text) ?: dateRangePatternDe.find(text)
        val year = range?.groupValues?.get(2)?.toIntOrNull()
        val month = range?.groupValues?.get(1)?.toIntOrNull()
        return FlexBalance(
            previous = previous, current = current, total = total,
            year = year, month = month,
            keyDate = parseKeyDate(text),
            credited = if (year != null && month != null) creditedDays(text, year, month) else emptyMap()
        )
    }

    /**
     * Same as [parseFlexBalance] for a statement whose period is known from elsewhere (batch import: the header or
     * the file name): the figures belong to [year]/[month], the credited days are read for that month.
     */
    fun parseFlexBalance(text: String, year: Int, month: Int): FlexBalance? =
        parseFlexBalance(text)?.copy(year = year, month = month, credited = creditedDays(text, year, month))

    private val keyDatePatterns = listOf(
        Regex("""(?:Key\s+Date|Stichtag)\s+(\d{2})\.(\d{2})\.(\d{4})""", RegexOption.IGNORE_CASE),
        Regex("""(?:up\s+to\s+and\s+including|bis\s+einschlie(?:ß|ss)lich)\s+(\d{2})\.(\d{2})\.(\d{4})""", RegexOption.IGNORE_CASE)
    )
    private val dayNumber = Regex(NUM)

    /** ISO date up to which the time system evaluated the statement ("Key Date 25.11.2031"), or null. */
    fun parseKeyDate(text: String): String? {
        for (pattern in keyDatePatterns) {
            val m = pattern.find(text) ?: continue
            val (day, month, year) = m.destructured
            val date = try { kotlinx.datetime.LocalDate(year.toInt(), month.toInt(), day.toInt()) } catch (e: Exception) { null }
            if (date != null) return date.toString()
        }
        return null
    }

    /**
     * Hours the time system credited on a day line ("Skel. Time"), or null. A day line ends with the columns
     * hours, planned, credited, flex, overtime: the credited time is the third number from the end. Lines with
     * fewer than four numbers (days off, continuation bookings) have none.
     */
    fun creditedHours(line: String): Double? {
        val numbers = dayNumber.findAll(line).toList()
        if (numbers.size < 4) return null
        val m = numbers[numbers.size - 3]
        val hours = m.groupValues[1].replace(".", "").replace(",", ".").toDoubleOrNull() ?: return null
        return if (m.groupValues[2].isNotEmpty()) -hours else hours
    }

    /** ISO date -> credited hours of every day line of the statement month. */
    private fun creditedDays(text: String, year: Int, month: Int): Map<String, Double> {
        val out = LinkedHashMap<String, Double>()
        for (line in text.split("\n")) {
            val trimmed = line.trim()
            val day = dayPattern.find(trimmed)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            val hours = creditedHours(trimmed) ?: continue
            val date = try { kotlinx.datetime.LocalDate(year, month, day) } catch (e: Exception) { continue }
            out[date.toString()] = hours
        }
        return out
    }

    private val timePattern = Regex("""(\d{2}):(\d{2})\s+(\d{2}):(\d{2})\s+(\d+[,\.]\d+)""")

    // A booking with one time: "08:13   :   0,00" (no end) or ":   17:00   0,00" (no start)
    private val startOnlyPattern = Regex("""(?<![\d:])(\d{2}):(\d{2})\s+:(?!\d)""")
    private val endOnlyPattern = Regex("""(?<![\d:]):\s+(\d{2}):(\d{2})(?![:\d])""")
    private val anyTime = Regex("""(?<!\d)\d{2}:\d{2}(?!\d)""")
    private val sectionEnd = Regex("""^(Monthly\s+Overview|Monats(?:übersicht|uebersicht)|Messages|Meldungen|Overview\s+for\s+the\s+period|Übersicht\s+für\s+den\s+Zeitraum|Absence\s+Entitlements|Abwesenheitsansprüche|Appendix|Anhang)""", RegexOption.IGNORE_CASE)
    private val messagesStart = Regex("""^(Messages|Meldungen)\s*$""", RegexOption.IGNORE_CASE)
    private val messagesEnd = Regex("""^(Overview\s+for\s+the\s+period|Übersicht\s+für\s+den\s+Zeitraum|Absence\s+Entitlements|Abwesenheitsansprüche|Appendix|Anhang|Monthly\s+Overview|Monats(?:übersicht|uebersicht))""", RegexOption.IGNORE_CASE)
    private val messageLine = Regex("""^(\d{2})\.(\d{2})\.(\d{4})\s+(\S.*)$""")
    private val messageTail = Regex("""(?:\s+\d{1,3}(?:\.\d{3})*,\d{2}-?)?(?:\s+(?:Note|Hinweis|Information|Info|Warning|Warnung|Error|Fehler))?\s*$""", RegexOption.IGNORE_CASE)
    private val pageFooter = Regex("""^(Page|Seite)\b""", RegexOption.IGNORE_CASE)
    private val weeklyTotal = Regex("""^(Weekly\s+Total|Wochensumme)""", RegexOption.IGNORE_CASE)
    private val noAbsence = setOf("off", "arbeitsfrei", "frei")

    private fun number(m: MatchResult): Double? {
        val v = m.groupValues[1].replace(".", "").replace(",", ".").toDoubleOrNull() ?: return null
        return if (m.groupValues[2].isNotEmpty()) -v else v
    }

    /**
     * Days and messages of a statement for the statement check (see [StatementCheck]); null without a statement
     * period in the text. [parse] is unchanged: it still returns only the complete bookings.
     */
    fun parseDetails(text: String): StatementDetails? {
        val range = dateRangePatternEn.find(text) ?: dateRangePatternDe.find(text) ?: filenamePattern.find(text)?.let { m ->
            // the file name pattern has (year, month); bring it into (month, year) order
            return parseDetailsFor(text, m.groupValues[1].toInt(), m.groupValues[2].toInt())
        } ?: return null
        val month = range.groupValues[1].toIntOrNull() ?: return null
        val year = range.groupValues[2].toIntOrNull() ?: return null
        return parseDetailsFor(text, year, month)
    }

    /** Same as [parseDetails] for a known statement period (batch import); null for an invalid month. */
    fun parseDetails(text: String, year: Int, month: Int): StatementDetails? = parseDetailsFor(text, year, month)

    private class DayBuilder(val date: String) {
        var planned = 0.0
        var credited: Double? = null
        var recorded: Double? = null
        val absences = ArrayList<String>()
        val incomplete = ArrayList<IncompleteBooking>()
        var unread = 0
        fun build() = DayInfo(date, planned, credited, recorded, absences.toList(), incomplete.toList(), unread)
    }

    private fun parseDetailsFor(text: String, year: Int, month: Int): StatementDetails? {
        if (month !in 1..12) return null
        val days = LinkedHashMap<String, DayBuilder>()
        val messages = ArrayList<StatementMessage>()
        var current: DayBuilder? = null
        var inDays = true
        var inMessages = false
        for (raw in text.split("\n")) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (messagesStart.matches(line)) { inMessages = true; inDays = false; current = null; continue }
            if (inMessages) {
                if (messagesEnd.containsMatchIn(line)) { inMessages = false; continue }
                val m = messageLine.find(line) ?: continue
                val rest = m.groupValues[4]
                if (pageFooter.containsMatchIn(rest) || !rest.first().isLetter()) continue
                val date = isoDate(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt()) ?: continue
                val msg = rest.replace(messageTail, "").trim()
                if (msg.isNotEmpty()) messages.add(StatementMessage(date, msg))
                continue
            }
            if (!inDays) continue
            if (sectionEnd.containsMatchIn(line)) { inDays = false; current = null; continue }
            if (weeklyTotal.containsMatchIn(line)) { current = null; continue }
            val dayMatch = dayPattern.find(line)
            var body = line
            if (dayMatch != null) {
                val date = isoDate(year, month, dayMatch.groupValues[1].toInt())
                current = date?.let { days.getOrPut(it) { DayBuilder(it) } }
                body = line.substring(dayMatch.range.last + 1).trim()
                current?.let { day ->
                    val numbers = dayNumber.findAll(body).toList()
                    if (numbers.size >= 4) {
                        number(numbers[numbers.size - 4])?.let { day.planned = it }
                        day.credited = number(numbers[numbers.size - 3])
                    }
                }
            }
            val day = current ?: continue
            if (isBookingLine(body)) {
                val hours = dayNumber.find(body)?.let { number(it) }
                when {
                    timePattern.containsMatchIn(body) -> {}
                    startOnlyPattern.containsMatchIn(body) ->
                        startOnlyPattern.find(body)!!.let { day.incomplete.add(IncompleteBooking(start = "${it.groupValues[1]}:${it.groupValues[2]}")) }
                    endOnlyPattern.containsMatchIn(body) ->
                        endOnlyPattern.find(body)!!.let { day.incomplete.add(IncompleteBooking(end = "${it.groupValues[1]}:${it.groupValues[2]}")) }
                    else -> { day.unread++; continue }
                }
                if (hours != null) day.recorded = TimeExact.sumHours(listOf(day.recorded ?: 0.0, hours))
                continue
            }
            // an absence type: the text before the first time or number, on the day line or on a line with times
            if (dayMatch == null && !anyTime.containsMatchIn(body)) continue
            val label = body.split(anyTime, 2)[0].split(dayNumber, 2)[0].trim().trimEnd(':').trim()
            if (label.isNotEmpty() && label.lowercase() !in noAbsence && label.any { it.isLetter() } && label !in day.absences) {
                day.absences.add(label)
            }
        }
        return StatementDetails(year, month, days.values.map { it.build() }, messages, parseKeyDate(text))
    }

    private fun isoDate(year: Int, month: Int, day: Int): String? =
        try { kotlinx.datetime.LocalDate(year, month, day).toString() } catch (e: Exception) { null }

    fun parse(text: String): List<ParsedWorkEntry> {

        // Extract month and year from header
        // English: "from DD.MM.YYYY to DD.MM.YYYY"
        // German: "vom DD.MM.YYYY bis DD.MM.YYYY"
        var dateRangeMatch = dateRangePatternEn.find(text)
        if (dateRangeMatch == null) {
            dateRangeMatch = dateRangePatternDe.find(text)
        }

        // If still no match, try to extract from filename pattern in text
        if (dateRangeMatch == null) {
            val filenameMatch = filenamePattern.find(text)
            if (filenameMatch != null) {
                val year = filenameMatch.groupValues[1]
                val month = filenameMatch.groupValues[2]
                return parseWithDate(text, month, year)
            }
            return emptyList()
        }

        val month = dateRangeMatch.groupValues[1]
        val year = dateRangeMatch.groupValues[2]

        return parseWithDate(text, month, year)
    }

    /** Same as [parse] for a known statement period (batch import: from the header or the file name). */
    fun parse(text: String, year: Int, month: Int): List<ParsedWorkEntry> =
        parseWithDate(text, month.toString().padStart(2, '0'), year.toString())

    private fun parseWithDate(text: String, month: String, year: String): List<ParsedWorkEntry> {
        val entries = mutableListOf<ParsedWorkEntry>()
        val lines = text.split("\n")

        // Pattern for SAP TimeStatement entries with both English and German weekdays:
        // English: "01 MO|TU|WE|TH|FR|SA|SU"
        // German: "01 MO|DI|MI|DO|FR|SA|SO"

        var currentDay: String? = null
        // Remote flag of the day line; used only for continuation lines without their own keyword
        var dayIsRemote = false

        for (line in lines) {
            val trimmedLine = line.trim()

            // Check if line starts with day number
            val dayMatch = dayPattern.find(trimmedLine)
            if (dayMatch != null) {
                currentDay = dayMatch.groupValues[1]
                dayIsRemote = isRemoteWorkLine(trimmedLine)
            }

            // Check for time entries
            if (currentDay != null) {
                val timeMatch = timePattern.find(trimmedLine)
                if (timeMatch != null) {
                    // Only real bookings count. Leave, flextime compensation and other absence
                    // lines also carry times (e.g. "Leave 08:00 16:30") but are not worked time.
                    if (!isBookingLine(trimmedLine) || isNonWorkLine(trimmedLine)) continue

                    val startHour = timeMatch.groupValues[1]
                    val startMin = timeMatch.groupValues[2]
                    val endHour = timeMatch.groupValues[3]
                    val endMin = timeMatch.groupValues[4]

                    val datum = "$year-$month-$currentDay"
                    val startTime = "$startHour:$startMin"
                    val endTime = "$endHour:$endMin"

                    // Each booking line decides for itself; only lines without a keyword
                    // inherit the day line's flag
                    val lineIsRemote = when {
                        isRemoteWorkLine(trimmedLine) -> true
                        isOfficeWorkLine(trimmedLine) -> false
                        else -> dayIsRemote
                    }

                    entries.add(ParsedWorkEntry(
                        datum = datum,
                        startTime = startTime,
                        endTime = endTime,
                        pauseMinutes = 0.0,   // set below from all sessions of the day
                        remoteHours = null,
                        isRemote = lineIsRemote
                    ))
                }
            }
        }

        return withStatementBreaks(entries)
    }

    /**
     * The statement's "Istz" is the booked time minus the legal break. The break of a day depends on
     * ALL of its bookings (gaps count as break), so it is assigned per day, not per booking.
     */
    private fun withStatementBreaks(entries: List<ParsedWorkEntry>): List<ParsedWorkEntry> {
        val result = entries.toMutableList()
        for ((_, indices) in entries.indices.groupBy { entries[it].datum }) {
            val pauses = TrackerCalculations.assignStatementBreaks(indices.map { entries[it].startTime to entries[it].endTime })
            indices.forEachIndexed { n, i -> result[i] = entries[i].copy(pauseMinutes = pauses[n]) }
        }
        return result
    }

    // Check if a line indicates remote work (English or German)
    private fun isRemoteWorkLine(line: String): Boolean {
        val lowerLine = line.lowercase()
        val remoteKeywords = listOf("remote work", "remote", "telearbeit", "home office", "homeoffice")
        return remoteKeywords.any { lowerLine.contains(it) }
    }

    // A booking row is labelled "Time Postings : ..." (EN) or "Zeitbuchungen : ..." (DE)
    private fun isBookingLine(line: String): Boolean = bookingLabel.containsMatchIn(line)

    // Lines with times that are not worked time (flextime compensation)
    private fun isNonWorkLine(line: String): Boolean {
        val lowerLine = line.lowercase()
        return listOf("gleitzeit", "flextime", "flex time", "flexitime").any { lowerLine.contains(it) }
    }

    // Check if a line indicates office work (English or German)
    private fun isOfficeWorkLine(line: String): Boolean {
        val lowerLine = line.lowercase()
        val officeKeywords = listOf("at work", "anwesend", "im büro", "büro")
        return officeKeywords.any { lowerLine.contains(it) }
    }
}
