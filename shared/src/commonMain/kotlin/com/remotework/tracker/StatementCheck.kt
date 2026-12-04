package com.remotework.tracker

import kotlinx.serialization.Serializable

/** How serious a finding of the statement check is: red = something is missing, yellow = please check. */
@Serializable
enum class CheckLevel { RED, YELLOW }

/** One finding of the statement check for one day ([date] ISO) with its text in German and English. */
@Serializable
data class CheckFinding(
    val date: String,
    val level: CheckLevel,
    val code: String,
    val textDe: String,
    val textEn: String
) {
    /** The key under which an acknowledgement is stored ("date|code"). */
    val key: String get() = "$date|$code"

    fun text(lang: String): String = if (lang == "en") textEn else textDe
}

/**
 * The check result of one statement month: the findings of the last imported statement and the findings the user
 * marked as checked ("date|code", see [CheckFinding.key]).
 */
@Serializable
data class MonthCheck(
    val keyDate: String? = null,
    val findings: List<CheckFinding> = emptyList(),
    val acknowledged: Set<String> = emptySet()
) {
    fun isAcknowledged(finding: CheckFinding): Boolean = finding.key in acknowledged
    val open: List<CheckFinding> get() = findings.filter { it.key !in acknowledged }
}

/**
 * Thresholds of the statement check: a day counts as "only morning" when every booking ends by [morningEnd], as
 * "only afternoon" when every booking starts at [afternoonStart] or later; a break longer than [maxGapMinutes] between
 * two bookings is worth a look; [hoursTolerance] is how far the bookings may differ from the "Hrs" column.
 */
data class CheckSettings(
    val morningEnd: String = "13:00",
    val afternoonStart: String = "12:00",
    val maxGapMinutes: Int = 90,
    val hoursTolerance: Double = 0.1
)

/**
 * Checks a time statement for days that are missing or incomplete (rules shared with the desktop app):
 * a workday is a day with planned hours > 0.
 */
object StatementCheck {
    const val INCOMPLETE_BOOKING = "INCOMPLETE_BOOKING"
    const val SYSTEM_MESSAGE = "SYSTEM_MESSAGE"
    const val NO_BOOKING = "NO_BOOKING"
    const val ONLY_MORNING = "ONLY_MORNING"
    const val ONLY_AFTERNOON = "ONLY_AFTERNOON"
    const val AUTO_DELIMITED = "AUTO_DELIMITED"
    const val LONG_GAP = "LONG_GAP"
    const val UNREAD_LINE = "UNREAD_LINE"
    const val HOURS_MISMATCH = "HOURS_MISMATCH"

    /** Order of the codes within one day and level. */
    val CODES = listOf(INCOMPLETE_BOOKING, SYSTEM_MESSAGE, NO_BOOKING, ONLY_MORNING, ONLY_AFTERNOON, UNREAD_LINE,
        AUTO_DELIMITED, LONG_GAP, HOURS_MISMATCH)

    /** Red findings that adding or editing an entry on their day marks as checked (the user fixed the day). */
    val FIXED_BY_EDIT = setOf(INCOMPLETE_BOOKING, NO_BOOKING, ONLY_MORNING, ONLY_AFTERNOON)

    private val clockOutMessage = Regex("""clock-?out\s+cannot\s+be\s+delimited|gehen\s+(?:kann\s+)?nicht\s+abgegrenzt|gehen\s+nicht\s+abgrenzbar""", RegexOption.IGNORE_CASE)
    private val notAtWorkMessage = Regex("""employee\s+not\s+at\s+work|mitarbeiter(?:in)?\s+nicht\s+anwesend""", RegexOption.IGNORE_CASE)
    private val autoDelimitedMessage = Regex("""pair\s+automatically\s+delimited|paar\s+automatisch\s+abgegrenzt""", RegexOption.IGNORE_CASE)

    private fun minutes(time: String): Int? {
        val p = time.trim().split(":")
        if (p.size != 2) return null
        val h = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        return h * 60 + m
    }

    /** "1,50 h" (German) or "1.50 h" (English). */
    private fun hoursText(hours: Double, lang: String): String {
        val cents = TimeExact.centiHours(TimeExact.seconds(hours))
        val text = "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
        return (if (lang == "en") text else text.replace('.', ',')) + " h"
    }

    private fun isWeekend(date: String): Boolean = try {
        val d = kotlinx.datetime.LocalDate.parse(date).dayOfWeek
        d == kotlinx.datetime.DayOfWeek.SATURDAY || d == kotlinx.datetime.DayOfWeek.SUNDAY
    } catch (e: Exception) { false }

    /**
     * The findings for the [days] and [messages] of a statement and the complete bookings ([sessions]) read from it:
     * one finding per day and code, sorted by day, red before yellow.
     */
    fun check(
        days: List<DayInfo>,
        sessions: List<ParsedWorkEntry>,
        messages: List<StatementMessage>,
        settings: CheckSettings = CheckSettings()
    ): List<CheckFinding> {
        val found = LinkedHashMap<String, CheckFinding>()
        fun add(date: String, level: CheckLevel, code: String, de: String, en: String) {
            val key = "$date|$code"
            val old = found[key]
            found[key] = if (old == null) CheckFinding(date, level, code, de, en)
            else if (code == SYSTEM_MESSAGE && de !in old.textDe.split("; ")) old.copy(textDe = old.textDe + "; " + de, textEn = old.textEn + "; " + en)
            else old
        }
        val dayByDate = days.associateBy { it.date }
        val sessionsByDate = sessions.groupBy { it.datum }
        val morningEnd = minutes(settings.morningEnd) ?: 13 * 60
        val afternoonStart = minutes(settings.afternoonStart) ?: 12 * 60

        for (day in days) {
            val workday = day.plannedHours > 0.0
            val absent = day.absences.isNotEmpty()
            val daySessions = (sessionsByDate[day.date] ?: emptyList())
                .mapNotNull { s -> val a = minutes(s.startTime); val b = minutes(s.endTime); if (a != null && b != null) a to b else null }
                .sortedBy { it.first }

            // R1 incomplete booking
            for (b in day.incomplete) {
                if (b.start != null && b.end == null) add(day.date, CheckLevel.RED, INCOMPLETE_BOOKING, "Gehen fehlt", "Clock-out missing")
                else if (b.end != null && b.start == null) add(day.date, CheckLevel.RED, INCOMPLETE_BOOKING, "Kommen fehlt", "Clock-in missing")
            }
            // R7 unread booking line
            if (day.unreadLines > 0) {
                add(day.date, CheckLevel.RED, UNREAD_LINE, "Buchungszeile nicht lesbar", "booking line could not be read")
            }
            // R3 no booking
            if (workday && daySessions.isEmpty() && day.incomplete.isEmpty() && !absent) {
                add(day.date, CheckLevel.RED, NO_BOOKING, "keine Arbeitszeit gebucht", "no working time booked")
            }
            // R4 only morning / only afternoon
            if (workday && daySessions.isNotEmpty() && !absent) {
                if (daySessions.all { it.second <= morningEnd }) {
                    add(day.date, CheckLevel.RED, ONLY_MORNING, "nur Vormittag gebucht", "only morning booked")
                } else if (daySessions.all { it.first >= afternoonStart }) {
                    add(day.date, CheckLevel.RED, ONLY_AFTERNOON, "nur Nachmittag gebucht", "only afternoon booked")
                }
            }
            // R8 hours differ from the statement
            val recorded = day.recordedHours
            if (daySessions.isNotEmpty() && recorded != null && day.incomplete.isEmpty() && day.unreadLines == 0) {
                // in whole seconds: the "Hrs" figures have two decimals, the bookings whole minutes
                val booked = daySessions.sumOf { (it.second - it.first).coerceAtLeast(0) } * TimeExact.SECONDS_PER_MINUTE
                if (kotlin.math.abs(booked - TimeExact.seconds(recorded)) > TimeExact.seconds(settings.hoursTolerance)) {
                    add(day.date, CheckLevel.YELLOW, HOURS_MISMATCH, "Stunden weichen vom Nachweis ab", "hours differ from the statement")
                }
            }
        }

        // R6 long break between two bookings (any day with bookings)
        for ((date, list) in sessionsByDate) {
            val times = list.mapNotNull { s -> val a = minutes(s.startTime); val b = minutes(s.endTime); if (a != null && b != null) a to b else null }
                .sortedBy { it.first }
            val longest = times.zipWithNext { a, b -> b.first - a.second }.maxOrNull() ?: continue
            if (longest > settings.maxGapMinutes) {
                val h = longest / 60.0
                add(date, CheckLevel.YELLOW, LONG_GAP, "Unterbrechung von ${hoursText(h, "de")} – prüfen", "break of ${hoursText(h, "en")} – check")
            }
        }

        // R2 / R5 messages of the time system
        for (msg in messages) {
            val day = dayByDate[msg.date]
            when {
                clockOutMessage.containsMatchIn(msg.text) ->
                    add(msg.date, CheckLevel.RED, SYSTEM_MESSAGE, msg.text, msg.text)
                notAtWorkMessage.containsMatchIn(msg.text) -> {
                    // a day the statement does not list counts as a workday from Monday to Friday
                    val workday = if (day != null) day.plannedHours > 0.0 else !isWeekend(msg.date)
                    val absent = day?.absences?.isNotEmpty() == true
                    if (workday && !absent) add(msg.date, CheckLevel.RED, SYSTEM_MESSAGE, msg.text, msg.text)
                }
                autoDelimitedMessage.containsMatchIn(msg.text) ->
                    add(msg.date, CheckLevel.YELLOW, AUTO_DELIMITED,
                        "vom System automatisch geschlossen – Zeiten prüfen", "closed automatically by the system – check times")
            }
        }

        return found.values.sortedWith(compareBy<CheckFinding>({ it.date }, { it.level.ordinal }, { CODES.indexOf(it.code) }))
    }

    /** The findings of a whole statement (days, messages and its complete bookings). */
    fun check(details: StatementDetails, sessions: List<ParsedWorkEntry>, settings: CheckSettings = CheckSettings()): List<CheckFinding> =
        check(details.days, sessions, details.messages, settings)
}
