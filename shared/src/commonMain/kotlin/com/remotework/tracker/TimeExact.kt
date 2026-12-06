package com.remotework.tracker

import kotlin.math.abs
import kotlin.math.floor

/**
 * Exact time arithmetic in whole seconds (same rules as the desktop app, `services/timeexact.py`).
 *
 * Times are entered as "HH:MM" and stored as hours (Double) for older versions and backups. Every duration, sum,
 * balance and comparison is done in whole seconds ([Long]) so rounding never adds up over days and months; hours are
 * rounded only where they are shown (two decimals, see [round2]).
 *
 * A stored hour value is turned back into seconds with [seconds] (rounded to the nearest second): values written by
 * older versions (e.g. 7.833333333333333 for 7 h 50 min) come back exactly, and statement values with two decimals
 * are exact as well (0.01 h = 36 s, so 41.50 h = 149400 s).
 */
object TimeExact {
    const val SECONDS_PER_MINUTE = 60L
    const val SECONDS_PER_HOUR = 3600L
    const val SECONDS_PER_DAY = 24 * SECONDS_PER_HOUR

    /** Half of the last shown decimal of an hour value (0.005 h): the precision of a statement figure. */
    const val HALF_CENT_SECONDS = 18L

    /** Nearest whole number, halves away from zero (kotlin.math.round rounds halves to even). */
    private fun roundHalfAway(v: Double): Long = if (v >= 0) floor(v + 0.5).toLong() else -floor(-v + 0.5).toLong()

    /** Seconds of [hours] (nearest second); 0 for null, NaN and infinite values. */
    fun seconds(hours: Double?): Long =
        if (hours == null || !hours.isFinite()) 0L else roundHalfAway(hours * SECONDS_PER_HOUR)

    /** Seconds of [minutes] (nearest second, e.g. a break of 7.5 min = 450 s); 0 for NaN and infinite values. */
    fun minuteSeconds(minutes: Double): Long = if (!minutes.isFinite()) 0L else roundHalfAway(minutes * SECONDS_PER_MINUTE)

    /** Hours of [seconds] (exact up to the precision of a Double). */
    fun hours(seconds: Long): Double = seconds.toDouble() / SECONDS_PER_HOUR

    /** [hours] cut to whole seconds (the value that is stored for an entry). */
    fun exact(hours: Double): Double = hours(seconds(hours))

    /** Sum of hour values, added up in whole seconds. */
    fun sumSeconds(values: Iterable<Double>): Long = values.fold(0L) { acc, h -> acc + seconds(h) }

    /** Sum of hour values in hours, added up in whole seconds (no float noise, no rounding). */
    fun sumHours(values: Iterable<Double>): Double = hours(sumSeconds(values))

    private fun asciiNumber(part: String): Long? =
        if (part.isEmpty() || part.length > 4 || part.any { it !in '0'..'9' }) null else part.toLong()

    /** Minutes or seconds of a clock time: exactly two ASCII digits 00-59 (like the desktop app). */
    private fun sixty(part: String): Long? =
        if (part.length != 2) null else asciiNumber(part)?.takeIf { it < 60 }

    /**
     * Seconds since midnight of a stored clock time "H:MM", "HH:MM" or "HH:MM:SS" (release 1.3.2), or null. Lenient on
     * the hour (data of older versions), but only ASCII digits; minutes and seconds 00-59 (release 1.3.3). Entering a time is checked strictly
     * ([TrackerCalculations.isValidTime]).
     */
    fun clockSeconds(text: String?): Long? {
        val parts = text?.trim()?.split(":") ?: return null
        if (parts.size != 2 && parts.size != 3) return null
        val h = asciiNumber(parts[0]) ?: return null
        val m = sixty(parts[1]) ?: return null
        val s = if (parts.size == 3) sixty(parts[2]) ?: return null else 0L
        return h * SECONDS_PER_HOUR + m * SECONDS_PER_MINUTE + s
    }

    /** Booked seconds from [start] to [end] ("HH:MM" or "HH:MM:SS"); an end before the start runs past midnight. */
    fun spanSeconds(start: String, end: String): Long {
        val s = clockSeconds(start) ?: 0L
        var e = clockSeconds(end) ?: 0L
        if (e < s) e += SECONDS_PER_DAY
        return e - s
    }

    /** Net seconds of a booking: [start] to [end] minus [pauseMinutes]. */
    fun netSeconds(start: String, end: String, pauseMinutes: Double): Long = spanSeconds(start, end) - minuteSeconds(pauseMinutes)

    /**
     * Exact decimal hundredths of [v] (rounded once, halves away from zero), parsing the decimal representation so
     * IEEE-754 halfway values like 1.005, 2.675 or 59.995 round cleanly as decimals (matches desktop `Fraction(str(v))`).
     */
    fun decimalCenti(v: Double): Long {
        if (!v.isFinite() || v == 0.0) return 0L
        val negative = v < 0.0
        val s = abs(v).toString().uppercase()
        val expIdx = s.indexOf('E')
        val mantissa = if (expIdx >= 0) s.substring(0, expIdx) else s
        val exp = if (expIdx >= 0) s.substring(expIdx + 1).toInt() else 0
        val dotIdx = mantissa.indexOf('.')
        val intDigits = if (dotIdx >= 0) mantissa.substring(0, dotIdx) else mantissa
        val fracDigits = if (dotIdx >= 0) mantissa.substring(dotIdx + 1) else ""
        val digits = (intDigits + fracDigits).trimStart('0').ifEmpty { return 0L }
        val shift = exp + 2 - fracDigits.length
        val rounded = when {
            shift >= 0 -> {
                if (digits.length + shift > 15) return roundHalfAway(v * 100.0)
                var acc = digits.toLong()
                repeat(shift) { acc *= 10L }
                acc
            }
            else -> {
                val cut = digits.length + shift
                val whole = if (cut <= 0) 0L else digits.substring(0, cut).toLong()
                val nextDigit = if (cut < 0) '0' else digits[cut]
                whole + if (nextDigit >= '5') 1L else 0L
            }
        }
        return if (negative) -rounded else rounded
    }

    /** Round a finite decimal hour value once to two decimals, halves away from zero (matches desktop `statement_round2`). */
    fun round2Decimal(hours: Double): Double = decimalCenti(hours) / 100.0

    /**
     * Seconds of a statement figure: statements print hours with two decimals, which are authoritative and exact
     * (41.50 h = 149400 s, -0.01 h = -36 s); rounded once to the hundredth without intermediate second rounding.
     */
    fun statementSeconds(hours: Double?): Long =
        if (hours == null || !hours.isFinite()) 0L else decimalCenti(hours) * 36L

    /**
     * Net seconds of one entry. The stored hours are the authority; when they agree with start, end and break within
     * 18 s (data of other versions may be stored rounded to two decimals), the exact time of start, end and break is
     * used. Same rule as the desktop app (`entry_net_seconds`).
     */
    fun entryNetSeconds(entry: WorkEntry): Long {
        val stored = seconds(entry.totalStundenHeute)
        if (clockSeconds(entry.startTime) == null || clockSeconds(entry.endTime) == null) return stored
        if (!entry.pauseMinutes.isFinite() || entry.pauseMinutes < 0) return stored
        val exact = spanSeconds(entry.startTime, entry.endTime) - minuteSeconds(entry.pauseMinutes)
        return if (abs(exact - stored) <= HALF_CENT_SECONDS) exact else stored
    }

    /** Remote seconds of one entry; remote hours equal to the net hours (within 18 s) are the exact net time. */
    fun entryRemoteSeconds(entry: WorkEntry): Long {
        val remote = seconds(entry.remoteStundenHeute)
        if (remote != 0L && abs(remote - seconds(entry.totalStundenHeute)) <= HALF_CENT_SECONDS) return entryNetSeconds(entry)
        return remote
    }

    /** Hundredths of an hour of [seconds], halves away from zero (36 s = 0.01 h). */
    fun centiHours(seconds: Long): Long {
        val a = abs(seconds)
        val c = (a * 100 + SECONDS_PER_HOUR / 2) / SECONDS_PER_HOUR
        return if (seconds < 0) -c else c
    }

    /**
     * Limit decisions are made at statement resolution ("like SAP: 2 decimals"): [seconds] is above [limitSeconds] only
     * when its value rounded to 0.01 h (36 s, halves away from zero) is above the limit rounded the same way, so the
     * rating agrees with the shown values (40 h + 12 s shows 40.00 and is not above 40 h; 40 h + 18 s shows 40.01).
     * Sums stay exact; only the comparison uses the rounded values. Same rule as the desktop app.
     */
    fun centiAbove(seconds: Long, limitSeconds: Long): Boolean = centiHours(seconds) > centiHours(limitSeconds)

    /** [seconds] below [limitSeconds] at statement resolution (see [centiAbove]). */
    fun centiBelow(seconds: Long, limitSeconds: Long): Boolean = centiHours(seconds) < centiHours(limitSeconds)

    /** [centiAbove] for hour values (taken to the second first). */
    fun centiAbove(hours: Double, limitHours: Double): Boolean = centiAbove(seconds(hours), seconds(limitHours))

    /** [centiBelow] for hour values (taken to the second first). */
    fun centiBelow(hours: Double, limitHours: Double): Boolean = centiBelow(seconds(hours), seconds(limitHours))

    /** Hundredths of an hour of the exact ratio [numSeconds] / [den], rounded once, halves away from zero. */
    fun centiHoursOfRatio(numSeconds: Long, den: Long): Long = divHalfAway(numSeconds * 100, den * SECONDS_PER_HOUR)

    /** [seconds] as hours rounded to two decimals, for display only (never add these up). */
    fun round2(seconds: Long): Double = centiHours(seconds) / 100.0

    /** [num] / [den] to the nearest whole number, halves away from zero, in integer arithmetic (0 when [den] is 0). */
    private fun divHalfAway(num: Long, den: Long): Long {
        if (den == 0L) return 0L
        val negative = (num < 0) != (den < 0)
        val a = abs(num)
        val b = abs(den)
        val q = (2 * a + b) / (2 * b)
        return if (negative) -q else q
    }

    private fun scaleOf(digits: Int): Long {
        var s = 1L
        repeat(digits) { s *= 10 }
        return s
    }

    /**
     * Hours of the exact ratio [numSeconds] / [den] (e.g. seconds per day), rounded once to [digits] decimals, halves
     * away from zero (desktop `hours(ratio(part, whole), digits)`); never rounded to the second first. 0 when [den] is 0.
     */
    fun ratioHours(numSeconds: Long, den: Long, digits: Int = 2): Double {
        val scale = scaleOf(digits)
        return divHalfAway(numSeconds * scale, den * SECONDS_PER_HOUR) / scale.toDouble()
    }

    /** The exact ratio [num] / [den] (e.g. days, months) rounded once to [digits] decimals, halves away from zero; 0 when [den] is 0. */
    fun ratioRounded(num: Long, den: Long, digits: Int = 1): Double {
        val scale = scaleOf(digits)
        return divHalfAway(num * scale, den) / scale.toDouble()
    }

    /** [hours] rounded to two decimals via whole seconds, for display only. */
    fun round2(hours: Double): Double = round2(seconds(hours))

    /** [part] in percent of [whole] (0 when [whole] is not positive). */
    fun percent(part: Long, whole: Long): Double = if (whole > 0) part.toDouble() / whole * 100.0 else 0.0

    /** [seconds] times [factor] (e.g. a quota of 40 % = 0.4), to the nearest second. */
    fun scale(seconds: Long, factor: Double): Long = if (!factor.isFinite()) 0L else roundHalfAway(seconds * factor)

    /** [seconds] times [percent] / 100, to the nearest second (avoids binary approximation of percent / 100). */
    fun scalePercent(seconds: Long, percent: Double): Long =
        if (!percent.isFinite()) 0L else roundHalfAway((seconds * percent) / 100.0)

    /** Integer division rounding up (for positive [divisor]). */
    fun ceilDiv(a: Long, divisor: Long): Long = -((-a).floorDiv(divisor))

    /** Integer division rounding down (for positive [divisor]). */
    fun floorDiv(a: Long, divisor: Long): Long = a.floorDiv(divisor)
}
