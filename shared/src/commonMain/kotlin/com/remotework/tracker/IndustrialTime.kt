package com.remotework.tracker

/**
 * Input with seconds and the "Industriezeit" (IZ, decimal hours) of a day (release 1.3.2, same rules as the desktop app).
 *
 * - Start and end: "HH:MM" or "HH:MM:SS" (strict, see [TrackerCalculations.isValidTime]); stored without seconds when
 *   they are zero ([TrackerCalculations.canonicalTime]).
 * - Break: whole or decimal minutes as before ("45", "45,5") or "MM:SS" / "H:MM:SS" ("45:30"); stored as minutes
 *   (seconds / 60).
 * - Remote part of a mixed entry: decimal hours as before ("4,25") or "H:MM" / "H:MM:SS" ("4:15:18"); stored as
 *   hours = seconds / 3600, not rounded.
 * - IZ: hours with two decimals, rounded once from the exact seconds, halves away from zero ([TimeExact.centiHours]).
 *   The first entry of a day (earliest start) shows the value of the whole day, every further entry its own value.
 *   A day with remote and office time also shows the split R + B: R = remote seconds of the day rounded, B = day - R in
 *   whole hundredths, so R + B is always exactly the day value.
 */
object IndustrialTime {

    // digits with at most one '.' or ',' ("45", "45,5", ".5"), the same rule as the desktop app (release 1.3.3)
    private val decimal = Regex("""^[0-9]*[.,]?[0-9]+$""")
    private val minutesSeconds = Regex("""^([0-9]{1,3}):([0-5][0-9])$""")
    private val hoursMinutesSeconds = Regex("""^([0-9]{1,2}):([0-5][0-9]):([0-5][0-9])$""")
    private val hoursMinutes = Regex("""^([0-9]{1,2}):([0-5][0-9])(?::([0-5][0-9]))?$""")

    private fun decimalOrNull(text: String): Double? {
        if (!decimal.matches(text)) return null
        return text.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    /**
     * Break in minutes from "45", "45,5" / "45.5" (minutes), "45:30" (minutes:seconds) or "1:05:30" (hours:minutes:seconds);
     * null for anything else (blank, signs, letters, seconds above 59, non-ASCII digits).
     */
    fun parsePauseMinutes(text: String): Double? {
        val v = text.trim()
        decimalOrNull(v)?.let { return it }
        minutesSeconds.matchEntire(v)?.let { m ->
            val sec = m.groupValues[1].toLong() * 60 + m.groupValues[2].toLong()
            return sec / 60.0
        }
        hoursMinutesSeconds.matchEntire(v)?.let { m ->
            val sec = m.groupValues[1].toLong() * 3600 + m.groupValues[2].toLong() * 60 + m.groupValues[3].toLong()
            return sec / 60.0
        }
        return null
    }

    /**
     * Remote hours from decimal hours ("4,25" / "4.25") or "H:MM" / "H:MM:SS" ("4:15:18" = 15318 s = 15318 / 3600 h,
     * not rounded); null for anything else.
     */
    fun parseRemoteHours(text: String): Double? {
        val v = text.trim()
        decimalOrNull(v)?.let { return it }
        hoursMinutes.matchEntire(v)?.let { m ->
            val sec = m.groupValues[1].toLong() * 3600 + m.groupValues[2].toLong() * 60 +
                (m.groupValues[3].takeIf { it.isNotEmpty() }?.toLong() ?: 0L)
            return TimeExact.hours(sec)
        }
        return null
    }

    private fun two(n: Long) = n.toString().padStart(2, '0')

    /** [value] * [factor] is a whole number of seconds (within float noise); false for NaN / infinity. */
    private fun wholeUnits(value: Double, factor: Double): Boolean {
        val exact = value * factor
        return exact.isFinite() && kotlin.math.abs(exact - kotlin.math.round(exact)) <= 1e-6
    }

    /** A decimal number without exponent ("0.0001", not "1.0E-4"), so the edit field reads it back unchanged. */
    internal fun plainDecimal(value: Double): String {
        if (!value.isFinite()) return value.toString()
        val text = value.toString()
        val e = text.indexOfFirst { it == 'E' || it == 'e' }
        if (e < 0) return text.removeSuffix(".0")
        val negative = text.startsWith("-")
        val mantissa = text.substring(if (negative) 1 else 0, e)
        val exp = text.substring(e + 1).toInt()
        val dot = mantissa.indexOf('.')
        val digits = mantissa.replace(".", "")
        val point = (if (dot < 0) mantissa.length else dot) + exp
        var out = when {
            point <= 0 -> "0." + "0".repeat(-point) + digits
            point >= digits.length -> digits + "0".repeat(point - digits.length)
            else -> digits.substring(0, point) + "." + digits.substring(point)
        }
        if ('.' in out) out = out.trimEnd('0').trimEnd('.')
        out = out.trimStart('0').let { if (it.isEmpty() || it.startsWith(".")) "0$it" else it }
        return if (negative) "-$out" else out
    }

    /** "HH:MM" for whole minutes, otherwise "HH:MM:SS" (seconds since midnight, wrapped mod 24 h like desktop). */
    fun clockText(seconds: Long): String {
        val wrapped = ((seconds % TimeExact.SECONDS_PER_DAY) + TimeExact.SECONDS_PER_DAY) % TimeExact.SECONDS_PER_DAY
        val h = wrapped / 3600
        val m = wrapped % 3600 / 60
        val s = wrapped % 60
        return if (s == 0L) "${two(h)}:${two(m)}" else "${two(h)}:${two(m)}:${two(s)}"
    }

    /** "h:mm:ss" of a duration (e.g. 29725 s = "8:15:25"); negative values with a leading "-". */
    fun durationText(seconds: Long): String {
        val a = kotlin.math.abs(seconds)
        val text = "${a / 3600}:${two(a % 3600 / 60)}:${two(a % 60)}"
        return if (seconds < 0) "-$text" else text
    }

    /** The break as shown: "45min" for whole minutes, "45:30 min" with seconds. */
    fun pauseText(pauseMinutes: Double): String {
        val sec = TimeExact.minuteSeconds(pauseMinutes)
        return if (sec % 60 == 0L) "${sec / 60}min" else "${sec / 60}:${two(sec % 60)} min"
    }

    /**
     * The break for the edit field: whole minutes as a number ("30"), otherwise "MM:SS" ("45:30", exact seconds). A break
     * that is no whole number of seconds (typed earlier as "45,123") stays as stored, so saving unchanged keeps it.
     */
    fun pauseFieldText(pauseMinutes: Double): String {
        if (!wholeUnits(pauseMinutes, 60.0)) return plainDecimal(pauseMinutes)
        val sec = TimeExact.minuteSeconds(pauseMinutes)
        return if (sec % 60 == 0L) (sec / 60).toString() else "${sec / 60}:${two(sec % 60)}"
    }

    /**
     * The remote hours for the edit field: values with at most two exact decimals (whole hundredths, 36 s) as decimal
     * hours like before ("4.25"), anything else as "H:MM:SS" so no second is lost.
     */
    fun remoteFieldText(hours: Double): String {
        if (!wholeUnits(hours, 3600.0)) return plainDecimal(hours)     // as stored (see pauseFieldText)
        val sec = TimeExact.seconds(hours)
        if (sec >= 0 && sec % 36 == 0L) {
            val c = sec / 36
            return "${c / 100}.${two(c % 100)}".trimEnd('0').trimEnd('.')
        }
        val a = kotlin.math.abs(sec)
        return if (a % 60 == 0L) "${a / 3600}:${two(a % 3600 / 60)}" else durationText(a)
    }

    /** Hundredths as a number without unit: "8,26" (decimal comma) or "8.26". */
    fun centiText(centi: Long, decimalComma: Boolean): String {
        val a = kotlin.math.abs(centi)
        val text = "${a / 100}${if (decimalComma) ',' else '.'}${two(a % 100)}"
        return if (centi < 0) "-$text" else text
    }

    /** IZ of one entry as shown on its card. */
    data class EntryIz(
        /** The entry is the first of its day (earliest start): it shows the day value. */
        val first: Boolean,
        /** The day has more than one entry (label "IZ Tag" on the first). */
        val multiple: Boolean,
        /** Shown value in hundredths of an hour (day for the first entry, the entry otherwise). */
        val centi: Long,
        /** Exact net seconds behind [centi] (day or entry). */
        val seconds: Long,
        /** Remote hundredths of the day (only for the first entry of a mixed day). */
        val remoteCenti: Long?,
        /** Office hundredths of the day = [centi] - [remoteCenti] (only for the first entry of a mixed day). */
        val officeCenti: Long?
    ) {
        val mixed: Boolean get() = remoteCenti != null
    }

    /** Exact net and remote seconds of a day's entries. */
    fun daySeconds(entries: List<WorkEntry>): Pair<Long, Long> =
        entries.sumOf { TimeExact.entryNetSeconds(it) } to entries.sumOf { TimeExact.entryRemoteSeconds(it) }

    /** The first entry of a day: earliest start (to the second), ties in list order. */
    fun firstOfDay(entries: List<WorkEntry>): WorkEntry? =
        entries.withIndex().minWithOrNull(compareBy({ TimeExact.clockSeconds(it.value.startTime) ?: Long.MAX_VALUE }, { it.index }))?.value

    /**
     * The IZ of [entry] among the entries of its day ([dayEntries], the entry itself included; it is added when missing).
     */
    fun entryIz(entry: WorkEntry, dayEntries: List<WorkEntry>): EntryIz {
        val day = if (dayEntries.any { it.id == entry.id }) dayEntries else dayEntries + entry
        val first = firstOfDay(day)?.id == entry.id
        val multiple = day.size > 1
        if (!first) {
            val sec = TimeExact.entryNetSeconds(entry)
            return EntryIz(false, multiple, TimeExact.centiHours(sec), sec, null, null)
        }
        val (net, remote) = daySeconds(day)
        val centi = TimeExact.centiHours(net)
        val mixed = remote > 0 && net - remote > 0
        val r = if (mixed) TimeExact.centiHours(remote) else null
        return EntryIz(true, multiple, centi, net, r, r?.let { centi - it })
    }
}
