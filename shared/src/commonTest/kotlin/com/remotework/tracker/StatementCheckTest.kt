package com.remotework.tracker

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Statement check (rules R1-R8, same as the desktop app): reading days, incomplete bookings, absences and messages
 * from a statement, and the findings per day. The statement texts follow the line layout of the time statements but
 * contain only invented round values (October 2030: the 1st is a Tuesday, the 31st a Thursday).
 */
class StatementCheckTest {

    private val header = """
        Time Statement
        from 01.10.2030 to 31.10.2030
        Month: October - 2030
        Individual Results for Each Day
        Day                                 from     to         Hrs          Plnd      Skel.     Flex       OT       DWS
    """.trimIndent()

    /** A day line with the columns Hrs, Plnd, Skel., Flex, OT. */
    private fun dayLine(dd: String, wd: String, type: String, from: String, to: String, hrs: String, plnd: String = "8,00", skel: String = "8,00") =
        "$dd $wd    $type    $from   $to             $hrs         $plnd         $skel           0,00         0,00 ZA01"

    private fun booking(dd: String, wd: String, from: String, to: String, hrs: String, type: String = "Time Postings : At work") =
        dayLine(dd, wd, type, from, to, hrs)

    private fun more(from: String, to: String, hrs: String, type: String = "Time Postings : At work") =
        "         $type           $from   $to             $hrs"

    private fun text(vararg lines: String, messages: List<String> = emptyList()): String {
        val msg = if (messages.isEmpty()) "" else "\n\nMessages\nDate              Message                                                               Hours     Type\n\n" +
            messages.joinToString("\n") + "\n                                                                               01.11.2030 Page 3/3\n" +
            "Overview for the period from 01.10.2030 to 31.10.2030\n                             31.03.2031                10,00           10,00"
        return header + "\n" + lines.joinToString("\n") + "\n\nMonthly Overview for Key Date 31.10.2030\nFlextime Balance Total                    10,00" + msg
    }

    private fun findings(t: String, settings: CheckSettings = CheckSettings()): List<CheckFinding> {
        val d = assertNotNull(SapTimeStatementParser.parseDetails(t))
        return StatementCheck.check(d.days, SapTimeStatementParser.parse(t), d.messages, settings)
    }

    private fun codes(t: String, settings: CheckSettings = CheckSettings()) = findings(t, settings).map { "${it.date.takeLast(2)} ${it.code}" }

    private val fullDay = booking("07", "MO", "08:00", "17:00", "9,00")

    // --- parser ---------------------------------------------------------------------------------

    @Test
    fun parserReadsPlannedCreditedAndRecordedHoursPerDay() {
        val t = text(dayLine("07", "MO", "Time Postings : At work", "08:00", "12:00", "4,00", "8,00", "8,50"), more("13:00", "17:00", "4,00"))
        val day = assertNotNull(SapTimeStatementParser.parseDetails(t)).days.single()
        assertEquals("2030-10-07", day.date)
        assertEquals(8.0, day.plannedHours)
        assertEquals(8.5, day.creditedHours)
        assertEquals(8.0, day.recordedHours)
        assertTrue(day.absences.isEmpty())
        assertTrue(day.incomplete.isEmpty())
        assertEquals(0, day.unreadLines)
    }

    @Test
    fun parserKeepsTheExistingResultsUnchanged() {
        val t = text(fullDay, booking("08", "TU", "08:00", "   :", "0,00"))
        // the incomplete booking is not a work entry: parse() returns only complete bookings as before
        assertEquals(listOf("2030-10-07"), SapTimeStatementParser.parse(t).map { it.datum })
    }

    @Test
    fun parserReadsBookingsWithOnlyOneTime() {
        val t = text(
            booking("07", "MO", "08:00", "   :", "0,00"),
            dayLine("08", "TU", "Time Postings : At work", "    :", "17:00", "0,00")
        )
        val days = assertNotNull(SapTimeStatementParser.parseDetails(t)).days
        assertEquals(listOf(IncompleteBooking(start = "08:00")), days[0].incomplete)
        assertEquals(listOf(IncompleteBooking(end = "17:00")), days[1].incomplete)
    }

    @Test
    fun parserReadsAbsenceTypesIncludingUnknownOnes() {
        val t = text(
            dayLine("07", "MO", "Leave", "08:00", "16:30", "8,00"),
            dayLine("08", "TU", "Flexitime Compensation", "08:00", "16:30", "8,00"),
            dayLine("09", "WE", "Business trip", "08:00", "16:30", "8,00"),
            dayLine("10", "TH", "Some New Absence", "08:00", "16:30", "8,00"),
            "11 FR    Holiday of the town",
            "         off"
        )
        val days = assertNotNull(SapTimeStatementParser.parseDetails(t)).days.associate { it.date.takeLast(2) to it.absences }
        assertEquals(listOf("Leave"), days["07"])
        assertEquals(listOf("Flexitime Compensation"), days["08"])
        assertEquals(listOf("Business trip"), days["09"])
        assertEquals(listOf("Some New Absence"), days["10"])
        assertEquals(listOf("Holiday of the town"), days["11"])
    }

    @Test
    fun parserReadsGermanAbsenceTypes() {
        val t = """
            Zeitnachweis
            vom 01.10.2030 bis 31.10.2030
            07 MO    Urlaub                          08:00    16:30            8,00           8,00         8,00         0,00         0,00
            08 DI    Gleitzeitausgleich              08:00    16:30            8,00           8,00         8,00         0,00         0,00
            09 MI    Krank                           08:00    16:30            8,00           8,00         8,00         0,00         0,00
            10 DO    Zeitbuchungen : Remote Work     08:00    17:00            9,00           8,00         8,50         0,50         0,00
        """.trimIndent()
        val d = assertNotNull(SapTimeStatementParser.parseDetails(t))
        assertEquals(listOf(listOf("Urlaub"), listOf("Gleitzeitausgleich"), listOf("Krank"), emptyList()), d.days.map { it.absences })
        assertTrue(StatementCheck.check(d.days, SapTimeStatementParser.parse(t), d.messages).isEmpty())
    }

    @Test
    fun parserReadsTheMessagesSectionWithoutPageFootersAndEntitlements() {
        val t = text(fullDay, messages = listOf(
            "07.10.2030        Clock-out cannot be delimited                                                   Note",
            "07.10.2030        Unapproved overtime exists                                             1,00    Note"
        ))
        val d = assertNotNull(SapTimeStatementParser.parseDetails(t))
        assertEquals(
            listOf(StatementMessage("2030-10-07", "Clock-out cannot be delimited"), StatementMessage("2030-10-07", "Unapproved overtime exists")),
            d.messages
        )
        assertEquals("2030-10", d.monthKey)
        assertEquals("2030-10-31", d.keyDate)
    }

    @Test
    fun textWithoutAStatementPeriodHasNoDetails() {
        assertNull(SapTimeStatementParser.parseDetails("no statement here"))
    }

    // --- R1 incomplete booking -----------------------------------------------------------------

    @Test
    fun onlyClockInIsAMissingClockOut() {
        val f = findings(text(booking("08", "TU", "08:00", "   :", "0,00"))).single()
        assertEquals(CheckLevel.RED, f.level)
        assertEquals(StatementCheck.INCOMPLETE_BOOKING, f.code)
        assertEquals("Gehen fehlt", f.textDe)
        assertEquals("Clock-out missing", f.textEn)
        assertEquals("2030-10-08", f.date)
    }

    @Test
    fun onlyClockOutIsAMissingClockIn() {
        val f = findings(text(dayLine("08", "TU", "Time Postings : At work", "    :", "17:00", "0,00"))).single()
        assertEquals(StatementCheck.INCOMPLETE_BOOKING, f.code)
        assertEquals("Kommen fehlt", f.textDe)
        assertEquals("Clock-in missing", f.textEn)
    }

    @Test
    fun incompleteBookingOnTheLastDayOfTheMonthIsFound() {
        val f = findings(text(fullDay, booking("31", "TH", "08:00", "   :", "0,00")))
        assertEquals(listOf("2030-10-31" to StatementCheck.INCOMPLETE_BOOKING), f.map { it.date to it.code })
    }

    @Test
    fun incompleteBookingAfterACompleteOneIsFoundAndNoBookingIsNot() {
        val c = codes(text(booking("08", "TU", "08:00", "12:00", "4,00"), more("12:30", "   :", "0,00")))
        assertEquals(listOf("08 INCOMPLETE_BOOKING", "08 ONLY_MORNING"), c)
    }

    // --- R2 system messages --------------------------------------------------------------------

    @Test
    fun clockOutMessageIsRedWithTheMessageText() {
        val f = findings(text(fullDay, messages = listOf("07.10.2030        Clock-out cannot be delimited                    Note"))).single()
        assertEquals(CheckLevel.RED, f.level)
        assertEquals(StatementCheck.SYSTEM_MESSAGE, f.code)
        assertEquals("Clock-out cannot be delimited", f.textDe)
        assertEquals("Clock-out cannot be delimited", f.textEn)
    }

    @Test
    fun notAtWorkMessageCountsOnlyOnAWorkdayWithoutAbsence() {
        val msg = { dd: String -> "$dd.10.2030        Employee not at work                    Note" }
        val t = text(
            fullDay,
            dayLine("08", "TU", "Leave", "08:00", "16:30", "8,00"),
            "12 SA",
            messages = listOf(msg("07"), msg("08"), msg("12"))
        )
        assertEquals(listOf("07 SYSTEM_MESSAGE"), codes(t))
    }

    @Test
    fun notAtWorkOnAWeekdayTheStatementDoesNotListIsRed() {
        val t = text(fullDay, messages = listOf("09.10.2030        Employee not at work                    Note"))
        assertEquals(listOf("09 SYSTEM_MESSAGE"), codes(t))
    }

    @Test
    fun twoMessagesOnTheSameDayGiveOneFindingPerCode() {
        val t = text(booking("08", "TU", "08:00", "   :", "0,00"), messages = listOf(
            "08.10.2030        Clock-out cannot be delimited                    Note",
            "08.10.2030        Pair automatically delimited                     Note",
            "08.10.2030        Employee not at work                             Note"
        ))
        val f = findings(t)
        assertEquals(listOf("INCOMPLETE_BOOKING", "SYSTEM_MESSAGE", "AUTO_DELIMITED"), f.map { it.code })
        assertEquals("Clock-out cannot be delimited; Employee not at work", f[1].textEn)
    }

    @Test
    fun otherMessagesAreNoFindings() {
        val t = text(fullDay, messages = listOf(
            "07.10.2030        Flex-time: yellow positive                                           1,00   Note",
            "07.10.2030        Unapproved overtime exists                                           1,00   Note"
        ))
        assertTrue(findings(t).isEmpty())
    }

    // --- R3 no booking -------------------------------------------------------------------------

    @Test
    fun workdayWithoutBookingIsRed() {
        val f = findings(text(fullDay, dayLine("08", "TU", "", "", "", "0,00"))).single()
        assertEquals("2030-10-08", f.date)
        assertEquals(StatementCheck.NO_BOOKING, f.code)
        assertEquals("keine Arbeitszeit gebucht", f.textDe)
        assertEquals("no working time booked", f.textEn)
    }

    @Test
    fun holidayWeekendAndAbsenceGiveNoNoBooking() {
        val t = text(
            fullDay,
            "03 TH    Day of German Unity",
            "         off",
            "05 SA",
            "06 SU",
            dayLine("08", "TU", "Leave", "08:00", "16:30", "8,00"),
            dayLine("09", "WE", "Flexitime Compensation", "08:00", "16:30", "8,00")
        )
        assertTrue(findings(t).isEmpty())
    }

    // --- R4 only morning / only afternoon ------------------------------------------------------

    @Test
    fun allBookingsEndingAtExactly13AreOnlyMorning() {
        val f = findings(text(booking("08", "TU", "08:00", "13:00", "5,00"))).single()
        assertEquals(StatementCheck.ONLY_MORNING, f.code)
        assertEquals("nur Vormittag gebucht", f.textDe)
        assertEquals("only morning booked", f.textEn)
    }

    @Test
    fun aBookingEndingAfter13IsNotOnlyMorning() {
        assertTrue(findings(text(booking("08", "TU", "08:00", "13:01", "5,02"))).isEmpty())
    }

    @Test
    fun allBookingsStartingAtExactly12AreOnlyAfternoon() {
        val f = findings(text(booking("08", "TU", "12:00", "18:00", "6,00"))).single()
        assertEquals(StatementCheck.ONLY_AFTERNOON, f.code)
        assertEquals("nur Nachmittag gebucht", f.textDe)
        assertEquals("only afternoon booked", f.textEn)
    }

    @Test
    fun aBookingStartingBefore12IsNotOnlyAfternoon() {
        assertTrue(findings(text(booking("08", "TU", "11:59", "18:00", "6,02"))).isEmpty())
    }

    @Test
    fun morningOnlyWithHalfDayLeaveIsFine() {
        val t = text(booking("08", "TU", "08:00", "12:00", "4,00"), more("12:00", "16:00", "4,00", type = "Leave"))
        assertTrue(findings(t).isEmpty())
    }

    @Test
    fun thresholdsCanBeChanged() {
        val t = text(booking("08", "TU", "08:00", "14:00", "6,00"))
        assertTrue(findings(t).isEmpty())
        assertEquals(listOf("08 ONLY_MORNING"), codes(t, CheckSettings(morningEnd = "14:00")))
    }

    // --- R5 automatically delimited ------------------------------------------------------------

    @Test
    fun pairAutomaticallyDelimitedIsYellow() {
        val f = findings(text(fullDay, messages = listOf("07.10.2030        Pair automatically delimited                    Note"))).single()
        assertEquals(CheckLevel.YELLOW, f.level)
        assertEquals(StatementCheck.AUTO_DELIMITED, f.code)
        assertEquals("vom System automatisch geschlossen – Zeiten prüfen", f.textDe)
        assertEquals("closed automatically by the system – check times", f.textEn)
    }

    // --- R6 long break -------------------------------------------------------------------------

    @Test
    fun aBreakOfExactly90MinutesIsFine() {
        assertTrue(findings(text(booking("08", "TU", "08:00", "12:00", "4,00"), more("13:30", "17:30", "4,00"))).isEmpty())
    }

    @Test
    fun aBreakOf91MinutesIsYellow() {
        val f = findings(text(booking("08", "TU", "08:00", "12:00", "4,00"), more("13:31", "17:31", "4,00"))).single()
        assertEquals(CheckLevel.YELLOW, f.level)
        assertEquals(StatementCheck.LONG_GAP, f.code)
        assertEquals("Unterbrechung von 1,52 h – prüfen", f.textDe)
        assertEquals("break of 1.52 h – check", f.textEn)
    }

    @Test
    fun theLongestOfSeveralBreaksIsNamedOnce() {
        val f = findings(text(booking("08", "TU", "07:00", "09:00", "2,00"), more("11:00", "12:00", "1,00"), more("15:00", "18:00", "3,00")))
        assertEquals(listOf("Unterbrechung von 3,00 h – prüfen"), f.map { it.textDe })
    }

    @Test
    fun maxGapCanBeChanged() {
        val t = text(booking("08", "TU", "08:00", "12:00", "4,00"), more("13:30", "17:30", "4,00"))
        assertEquals(listOf("08 LONG_GAP"), codes(t, CheckSettings(maxGapMinutes = 60)))
    }

    // --- R7 unread line ------------------------------------------------------------------------

    @Test
    fun aBookingLineThatCannotBeReadIsRed() {
        val f = findings(text(fullDay, "08 TU    Time Postings : At work           8:00   17:00             9,00         8,00         8,00           0,00         0,00 ZA01"))
        assertEquals(listOf("2030-10-08" to StatementCheck.UNREAD_LINE), f.map { it.date to it.code }.filter { it.second != StatementCheck.NO_BOOKING })
        val unread = f.first { it.code == StatementCheck.UNREAD_LINE }
        assertEquals(CheckLevel.RED, unread.level)
        assertEquals("Buchungszeile nicht lesbar", unread.textDe)
        assertEquals("booking line could not be read", unread.textEn)
    }

    // --- R8 hours mismatch ---------------------------------------------------------------------

    @Test
    fun hoursDifferingFromTheHrsColumnAreYellow() {
        val f = findings(text(booking("08", "TU", "08:00", "17:00", "8,50"))).single()
        assertEquals(CheckLevel.YELLOW, f.level)
        assertEquals(StatementCheck.HOURS_MISMATCH, f.code)
        assertEquals("Stunden weichen vom Nachweis ab", f.textDe)
        assertEquals("hours differ from the statement", f.textEn)
    }

    @Test
    fun hoursWithinTheToleranceAreFine() {
        assertTrue(findings(text(booking("08", "TU", "08:00", "17:00", "8,90"), booking("09", "WE", "08:00", "17:00", "9,10"))).isEmpty())
    }

    @Test
    fun noHoursMismatchOnADayWithoutBookings() {
        // a leave day with 8.00 h in the Hrs column but no complete booking: nothing to compare (same as the desktop app)
        val leave = DayInfo("2030-10-08", plannedHours = 8.0, creditedHours = 8.0, recordedHours = 8.0, absences = listOf("Leave"))
        assertEquals(emptyList(), StatementCheck.check(listOf(leave), emptyList(), emptyList()))
        // a booked day with differing hours still is a mismatch
        val booked = ParsedWorkEntry("2030-10-09", "08:00", "12:00", 0.0, null)
        val worked = DayInfo("2030-10-09", plannedHours = 0.0, recordedHours = 8.0)
        assertEquals(listOf(StatementCheck.HOURS_MISMATCH), StatementCheck.check(listOf(worked), listOf(booked), emptyList()).map { it.code })
    }

    @Test
    fun noHoursMismatchOnADayWithAnIncompleteBooking() {
        val c = codes(text(booking("08", "TU", "08:00", "17:00", "1,00"), more("17:30", "   :", "0,00")))
        assertEquals(listOf("08 INCOMPLETE_BOOKING"), c)
    }

    // --- order ---------------------------------------------------------------------------------

    @Test
    fun findingsAreSortedByDateRedBeforeYellow() {
        val t = text(
            booking("09", "WE", "08:00", "12:00", "4,00"), more("14:00", "17:00", "3,00"),
            booking("08", "TU", "08:00", "   :", "0,00"),
            messages = listOf("08.10.2030        Pair automatically delimited                    Note")
        )
        val f = findings(t)
        assertEquals(listOf("08 INCOMPLETE_BOOKING", "08 AUTO_DELIMITED", "09 LONG_GAP"), f.map { "${it.date.takeLast(2)} ${it.code}" })
        assertEquals(listOf(CheckLevel.RED, CheckLevel.YELLOW, CheckLevel.YELLOW), f.map { it.level })
    }

    @Test
    fun aCompleteMonthHasNoFindings() {
        assertTrue(findings(text(fullDay, booking("08", "TU", "07:30", "16:30", "9,00"), "12 SA", "13 SU")).isEmpty())
    }
}
