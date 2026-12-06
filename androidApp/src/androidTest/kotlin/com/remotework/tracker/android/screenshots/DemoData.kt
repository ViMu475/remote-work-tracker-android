package com.remotework.tracker.android.screenshots

import com.remotework.tracker.BavarianHolidays
import com.remotework.tracker.CheckFinding
import com.remotework.tracker.CheckLevel
import com.remotework.tracker.MonthCheck
import com.remotework.tracker.StatementCheck
import com.remotework.tracker.FlexBalance
import com.remotework.tracker.MonthData
import com.remotework.tracker.ParsedWorkEntry
import com.remotework.tracker.TrackerRepository
import com.remotework.tracker.TrackerState
import com.remotework.tracker.WorkLocations
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.IsoFields
import java.time.YearMonth

/**
 * The FICTIONAL demo state of the feature screenshots (year 2030, invented round values; the desktop screenshots
 * use the same data). It is built with the app's own repository functions, so every derived number (history,
 * quarter, flextime trend, monitor) is consistent:
 *  - July to October 2030: one statement per month (each working day 08:00-16:45, break 30 = 8.25 h; Monday and the
 *    Thursday of even ISO weeks remote, the other days at the office) with the month-end flextime 22 / 27 / 32 / 37 h, then the month
 *    is closed (it moves into the history and the flextime trend).
 *  - November 2030: the statement up to the key date Friday 22.11.2030 (37.00 + 4.50 = 41.50 h); nine days
 *    08:00-17:00 (8.50 h), six days 08:00-16:30 (8.00 h). The imports of 20.-22.11. were made exact to the second by
 *    hand (see [exactDays]: a mixed entry, an office day of 8:00:18, a day with a remote morning and an office
 *    afternoon); each stays within 18 s of the statement's 8.00 h, so the flextime does not change.
 *  - Two findings of the statement check for November (red 19.11. "only morning", yellow 21.11. "break of 2.0 h").
 * "Today" is Monday 25.11.2030 (the emulator clock is set by tools/screenshots/android_feature_screenshots.sh).
 */
object DemoData {
    const val YEAR = 2030
    val TODAY: LocalDate = LocalDate.of(2030, 11, 25)
    val KEY_DATE: LocalDate = LocalDate.of(2030, 11, 22)
    const val EDITED_DAY = "2030-11-21"

    private val closedMonths = listOf(7 to 22.0, 8 to 27.0, 9 to 32.0, 10 to 37.0)   // month -> flextime at its end
    private val longNovemberDays = setOf(4, 5, 6, 7, 11, 12, 13, 14, 18)

    private fun workdays(month: Int, lastDay: Int? = null): List<LocalDate> {
        val ym = YearMonth.of(YEAR, month)
        return (1..(lastDay ?: ym.lengthOfMonth())).map { ym.atDay(it) }
            .filter { it.dayOfWeek.value <= 5 && !BavarianHolidays.isHoliday(it.toString()) }
    }

    /** Remote on Mondays, and on Thursdays of even ISO weeks; every other working day at the office (same as the desktop demo). */
    private fun isRemoteDay(day: LocalDate) = day.dayOfWeek == DayOfWeek.MONDAY ||
        (day.dayOfWeek == DayOfWeek.THURSDAY && day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) % 2 == 0)

    private fun session(day: LocalDate, start: String, end: String) =
        ParsedWorkEntry(day.toString(), start, end, 30.0, null, isRemote = isRemoteDay(day))

    fun novemberSessions(): List<ParsedWorkEntry> = workdays(11, KEY_DATE.dayOfMonth).map {
        session(it, "08:00", if (it.dayOfMonth in longNovemberDays) "17:00" else "16:30")
    }

    fun novemberBalance() = FlexBalance(
        previous = 37.0, current = 4.5, total = 41.5, year = YEAR, month = 11, keyDate = KEY_DATE.toString(),
        credited = novemberSessions().associate { it.datum to if (it.endTime == "17:00") 8.5 else 8.0 }
    )

    private class Exact(val start: String, val end: String, val pause: Double, val location: String, val remote: Double? = null)

    /**
     * Wed 20.11.: one mixed entry, 3:31:12 of it remote (3.52 + 4.48 = 8.00 decimal hours).
     * Thu 21.11.: office, to the second: 8:00:18 net = 8.01 decimal hours (18 s: still the statement's 8.00 h).
     * Fri 22.11.: two entries, the morning remote, the afternoon at the office (4.24 + 3.76 = 8.00 decimal hours).
     */
    private val exactDays = linkedMapOf(
        "$YEAR-11-20" to listOf(Exact("08:00", "16:30", 30.0, WorkLocations.MIXED, remote = 12672 / 3600.0)),
        EDITED_DAY to listOf(Exact("07:41:27", "16:11:45", 30.0, WorkLocations.OFFICE)),
        "$YEAR-11-22" to listOf(
            Exact("07:52:14", "12:06:39", 0.0, WorkLocations.REMOTE),
            Exact("12:36:39", "16:22:14", 0.0, WorkLocations.OFFICE)
        )
    )

    fun build(repository: TrackerRepository): TrackerState {
        var state = repository.recalculateMonthlyTotals(
            TrackerState(
                aktuellerMonat = "Juli", aktuellesJahr = YEAR,
                currentMonthData = MonthData("Juli", YEAR, 40.0, 0.0, 0.0, 0.0, 0.0),
                currentQuartal = "Q3/$YEAR", language = "de", darkMode = false
            )
        )
        for ((month, total) in closedMonths) {
            val sessions = workdays(month).map { session(it, "08:00", "16:45") }
            val last = YearMonth.of(YEAR, month).atEndOfMonth()
            val balance = FlexBalance(previous = total - 5.0, current = 5.0, total = total, year = YEAR, month = month, keyDate = last.toString())
            val imported = repository.importStatement(state, sessions, balance)
            check(imported.errors.isEmpty()) { "demo import $month: ${imported.errors}" }
            state = repository.closeSpecificMonth(imported.state, YEAR, month).first
        }
        val november = repository.importStatement(state, novemberSessions(), novemberBalance())
        check(november.errors.isEmpty()) { "demo import 11: ${november.errors}" }
        state = november.state
        // entries made exact by hand (release 1.3.2: times to the second), each day within 18 s of the 8.00 h the
        // statement credited, so the flextime stays the same (same days and times as the desktop demo)
        for ((day, entries) in exactDays) {
            val imported = state.dailyRecords.getValue(day).single()
            entries.forEachIndexed { i, e ->
                val result = if (i == 0) repository.updateEntry(state, imported.id, day, e.start, e.end, e.pause, e.remote, e.location)
                else repository.addWorkEntry(state, day, e.start, e.end, e.pause, e.remote, e.location)
                state = result.state ?: error("demo entry $day failed: ${result.error}")
            }
        }
        // two invented findings of the statement check for the "Offene Punkte" of the overview (red 19.11., yellow 21.11.)
        state = state.copy(
            statementChecks = state.statementChecks + ("$YEAR-11" to MonthCheck(
                keyDate = KEY_DATE.toString(),
                findings = listOf(
                    CheckFinding("$YEAR-11-19", CheckLevel.RED, StatementCheck.ONLY_MORNING, "nur Vormittag gebucht", "only morning booked"),
                    CheckFinding("$YEAR-11-21", CheckLevel.YELLOW, StatementCheck.LONG_GAP, "Unterbrechung von 2,0 h – prüfen", "break of 2.0 h – check")
                )
            ))
        )
        return repository.switchToMonth(state, YEAR, 11)
    }
}
