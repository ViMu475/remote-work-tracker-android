package com.remotework.tracker

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Release 1.3.2: input with seconds and the "Industriezeit" (IZ) of a day. The vectors V1-V14 of the shared spec are
 * checked through the calculation functions here (and through the repository in SecondsEntryTest). Invented values.
 */
class IndustrialTimeTest {

    private val day = "2030-03-05"

    /** An entry as the repository stores it (net and remote hours = exact seconds / 3600). */
    private fun entry(id: String, start: String, end: String, pause: Double, location: String = WorkLocations.REMOTE, remoteSeconds: Long? = null): WorkEntry {
        val net = TimeExact.netSeconds(start, end, pause)
        val remote = when (location) {
            WorkLocations.OFFICE -> 0L
            WorkLocations.MIXED -> remoteSeconds!!
            else -> net
        }
        return WorkEntry(id, day, start, end, pause, TimeExact.hours(remote), TimeExact.hours(net), location = location)
    }

    private fun net(start: String, end: String, pause: Double) = TrackerCalculations.calculateNetHours(start, end, pause)

    // ---- clock times with seconds ----

    @Test
    fun clockSecondsReadsTimesWithAndWithoutSeconds() {
        assertEquals(29177L, TimeExact.clockSeconds("08:06:17"))
        assertEquals(29100L, TimeExact.clockSeconds("08:05"))
        assertEquals(29100L, TimeExact.clockSeconds("08:05:00"))
        assertEquals(86399L, TimeExact.clockSeconds("23:59:59"))
        assertEquals(30600L, TimeExact.clockSeconds("8:30"))            // older data stays readable
        assertNull(TimeExact.clockSeconds("08:05:"))
        assertNull(TimeExact.clockSeconds("08:06:17:01"))
        assertNull(TimeExact.clockSeconds("٠٨:٠٠"))                    // only ASCII digits
        assertNull(TimeExact.clockSeconds("-1:30"))
        assertNull(TimeExact.clockSeconds(""))
    }

    @Test
    fun v14_invalidTimesAreRejected() {
        for (bad in listOf("24:00", "12:60", "12:00:60", "8:00", "٠٨:٠٠", "12:00:", "12:00:5", "24:00:00", " 12:00", "12:00 ", "1200", "12.00", "12:00:00\n")) {
            assertFalse(TrackerCalculations.isValidTime(bad), "must be invalid: '$bad'")
        }
        for (ok in listOf("00:00", "00:00:00", "08:06:17", "23:59:59", "12:00")) assertTrue(TrackerCalculations.isValidTime(ok), ok)
    }

    @Test
    fun v13_canonicalTimeDropsZeroSeconds() {
        assertEquals("08:05", TrackerCalculations.canonicalTime("08:05:00"))
        assertEquals("08:05", TrackerCalculations.canonicalTime("08:05"))
        assertEquals("08:06:17", TrackerCalculations.canonicalTime("08:06:17"))
        assertEquals("00:00", TrackerCalculations.canonicalTime("00:00:00"))
        assertEquals("08:00:60", TrackerCalculations.canonicalTime("08:00:60"))   // invalid stays as is (rejected later)
        assertEquals("08:5:00", TrackerCalculations.canonicalTime("08:5:00"))
    }

    @Test
    fun timeToSecondsAndMinutesStayCompatible() {
        assertEquals(29177L, TrackerCalculations.timeToSeconds("08:06:17"))
        assertEquals(0L, TrackerCalculations.timeToSeconds("kaputt"))
        assertEquals(485, TrackerCalculations.timeToMinutes("08:05"))     // minute-based statement import unchanged
        assertEquals(0, TrackerCalculations.timeToMinutes("08:06:17"))
    }

    // ---- break and remote input ----

    @Test
    fun v11_pauseWithSeconds() {
        assertEquals(45.5, IndustrialTime.parsePauseMinutes("45:30"))
        assertEquals(2730L, TimeExact.minuteSeconds(IndustrialTime.parsePauseMinutes("45:30")!!))
        assertEquals(60.5, IndustrialTime.parsePauseMinutes("1:00:30"))
        assertEquals(29.0 + 59.0 / 60, IndustrialTime.parsePauseMinutes("29:59"))
        assertEquals(1799L, TimeExact.minuteSeconds(IndustrialTime.parsePauseMinutes("29:59")!!))
        assertEquals(45.0, IndustrialTime.parsePauseMinutes("45"))
        assertEquals(45.5, IndustrialTime.parsePauseMinutes("45,5"))
        assertEquals(45.5, IndustrialTime.parsePauseMinutes(" 45.5 "))
        assertEquals(0.0, IndustrialTime.parsePauseMinutes("0:00"))
    }

    @Test
    fun pauseRejectsInvalidInput() {
        for (bad in listOf("", " ", "45:60", "45:", ":30", "-5", "+5", "1:60:00", "1:00:60", "45:3", "abc", "NaN", "٤٥", "45:30:10:1", "1e3", "4,5,6")) {
            assertNull(IndustrialTime.parsePauseMinutes(bad), "must be invalid: '$bad'")
        }
    }

    @Test
    fun remoteHoursAsDecimalOrClock() {
        assertEquals(4.25, IndustrialTime.parseRemoteHours("4,25"))
        assertEquals(4.25, IndustrialTime.parseRemoteHours("4.25"))
        assertEquals(4.25, IndustrialTime.parseRemoteHours("4:15"))
        assertEquals(15318.0 / 3600, IndustrialTime.parseRemoteHours("4:15:18"))       // not rounded to 2 decimals
        assertEquals(15318L, TimeExact.seconds(IndustrialTime.parseRemoteHours("4:15:18")))
        assertEquals(4.0, IndustrialTime.parseRemoteHours("4:00:00"))
        assertEquals(0.0, IndustrialTime.parseRemoteHours("0"))
        for (bad in listOf("", "4:60", "4:15:60", "-4", "4:", "4,25h", "vier", "٤:١٥")) assertNull(IndustrialTime.parseRemoteHours(bad), bad)
    }

    @Test
    fun fieldTextsRoundTripWithoutLosingSeconds() {
        assertEquals("30", IndustrialTime.pauseFieldText(30.0))
        assertEquals("45:30", IndustrialTime.pauseFieldText(45.5))
        assertEquals("29:59", IndustrialTime.pauseFieldText(IndustrialTime.parsePauseMinutes("29:59")!!))
        assertEquals("4.25", IndustrialTime.remoteFieldText(4.25))
        assertEquals("4.5", IndustrialTime.remoteFieldText(4.5))
        assertEquals("8", IndustrialTime.remoteFieldText(8.0))
        assertEquals("0", IndustrialTime.remoteFieldText(0.0))
        assertEquals("4:15:18", IndustrialTime.remoteFieldText(15318.0 / 3600))
        assertEquals("4:10", IndustrialTime.remoteFieldText(15000.0 / 3600))
        for (text in listOf("4:15:18", "4:10", "4.25", "0")) {
            val h = IndustrialTime.parseRemoteHours(text)!!
            assertEquals(TimeExact.seconds(h), TimeExact.seconds(IndustrialTime.parseRemoteHours(IndustrialTime.remoteFieldText(h))))
        }
    }

    // ---- display texts ----

    @Test
    fun displayTexts() {
        assertEquals("8:15:25", IndustrialTime.durationText(29725))
        assertEquals("0:00:00", IndustrialTime.durationText(0))
        assertEquals("25:00:01", IndustrialTime.durationText(90001))
        assertEquals("-0:00:36", IndustrialTime.durationText(-36))
        assertEquals("45min", IndustrialTime.pauseText(45.0))
        assertEquals("45:30 min", IndustrialTime.pauseText(45.5))
        assertEquals("0min", IndustrialTime.pauseText(0.0))
        assertEquals("8,26", IndustrialTime.centiText(826, true))
        assertEquals("8.26", IndustrialTime.centiText(826, false))
        assertEquals("0,05", IndustrialTime.centiText(5, true))
        assertEquals("-0,05", IndustrialTime.centiText(-5, true))
        assertEquals("08:05", IndustrialTime.clockText(29100))
        assertEquals("08:06:17", IndustrialTime.clockText(29177))
    }

    // ---- vectors through the calculation ----

    @Test
    fun v1_netIzAndNoWarning() {
        val r = net("08:06:17", "17:21:42", 60.0)
        assertEquals(33325L, TimeExact.seconds(r.grossHours))
        assertEquals(29725L, r.netSeconds)
        assertNull(r.pauseWarning)
        val iz = IndustrialTime.entryIz(entry("a", "08:06:17", "17:21:42", 60.0), listOf(entry("a", "08:06:17", "17:21:42", 60.0)))
        assertEquals(826L, iz.centi)
        assertEquals("8:15:25", IndustrialTime.durationText(iz.seconds))
        assertTrue(iz.first); assertFalse(iz.multiple); assertFalse(iz.mixed)
    }

    @Test
    fun v2_v3_singleEntries() {
        assertEquals(15330L, net("07:45:10", "12:00:40", 0.0).netSeconds)
        assertEquals(426L, TimeExact.centiHours(15330))
        assertEquals(13787L, net("12:30:05", "16:19:52", 0.0).netSeconds)
        assertEquals(383L, TimeExact.centiHours(13787))
    }

    @Test
    fun v2v3_dayWithRemoteAndOfficeEntry() {
        val v2 = entry("v2", "07:45:10", "12:00:40", 0.0, WorkLocations.REMOTE)
        val v3 = entry("v3", "12:30:05", "16:19:52", 0.0, WorkLocations.OFFICE)
        val dayEntries = listOf(v3, v2)                                 // order in the list does not matter
        val first = IndustrialTime.entryIz(v2, dayEntries)
        assertTrue(first.first); assertTrue(first.multiple)
        assertEquals(29117L, first.seconds)
        assertEquals(809L, first.centi)                                 // "8,09 IZ Tag"
        assertEquals("8:05:17", IndustrialTime.durationText(first.seconds))
        assertEquals(426L, first.remoteCenti)
        assertEquals(383L, first.officeCenti)
        val further = IndustrialTime.entryIz(v3, dayEntries)
        assertFalse(further.first); assertTrue(further.multiple)
        assertEquals(383L, further.centi)                               // dashed mark with its own value
        assertEquals(13787L, further.seconds)
        assertNull(further.remoteCenti)
        assertEquals(v2, IndustrialTime.firstOfDay(dayEntries))
    }

    @Test
    fun v4_pauseWarningAtSixHoursToTheSecond() {
        assertNotNull(net("08:00:00", "14:00:00", 0.0).pauseWarning)
        assertNull(net("08:00:00", "13:59:59", 0.0).pauseWarning)
        assertNotNull(net("08:00:00", "17:00:00", 30.0).pauseWarning)  // 9 h needs 45 min
        assertNull(net("08:00:00", "16:59:59", 30.0).pauseWarning)
    }

    @Test
    fun v5_pauseWithSecondsAgainstTheRule() {
        assertNotNull(net("08:00", "15:00", IndustrialTime.parsePauseMinutes("29:59")!!).pauseWarning)
        assertNull(net("08:00", "15:00", IndustrialTime.parsePauseMinutes("30:00")!!).pauseWarning)
    }

    @Test
    fun v6_overMidnight() {
        val r = net("22:00:30", "06:00:15", IndustrialTime.parsePauseMinutes("30:00")!!)
        assertEquals(28785L, TimeExact.seconds(r.grossHours))
        assertEquals(26985L, r.netSeconds)
        assertEquals(750L, TimeExact.centiHours(r.netSeconds))
    }

    @Test
    fun v7_roundingHalfAwayFromZero() {
        assertEquals(28818L, net("08:00:00", "16:30:18", 30.0).netSeconds)
        assertEquals(801L, TimeExact.centiHours(28818))                // 800.5 -> 8,01
        assertEquals(800L, TimeExact.centiHours(net("08:00:00", "16:30:17", 30.0).netSeconds))
    }

    @Test
    fun v8_mixedEntrySplit() {
        val e = entry("v8", "08:06:17", "17:21:42", 60.0, WorkLocations.MIXED, remoteSeconds = TimeExact.seconds(IndustrialTime.parseRemoteHours("4:00:00")))
        val iz = IndustrialTime.entryIz(e, listOf(e))
        assertEquals(826L, iz.centi)
        assertEquals(400L, iz.remoteCenti)
        assertEquals(426L, iz.officeCenti)
        assertFalse(iz.multiple)
    }

    @Test
    fun v9_officePartIsDayMinusRemoteInHundredths() {
        val e = entry("v9", "08:00:00", "17:00:36", 30.0, WorkLocations.MIXED, remoteSeconds = TimeExact.seconds(IndustrialTime.parseRemoteHours("4:15:18")))
        val iz = IndustrialTime.entryIz(e, listOf(e))
        assertEquals(30636L, iz.seconds)
        assertEquals(851L, iz.centi)
        assertEquals(426L, iz.remoteCenti)                              // 15318 s = 4.255 h -> 4,26
        assertEquals(425L, iz.officeCenti)                              // not 4,26: R + B = 8,51
        assertEquals(iz.centi, iz.remoteCenti!! + iz.officeCenti!!)
    }

    @Test
    fun v10_overlapToTheSecond() {
        val a = entry("a", "08:00:00", "12:00:00", 0.0)
        assertNull(TrackerCalculations.checkTimeOverlap(day, "12:00:00", "16:00", listOf(a)))
        assertNull(TrackerCalculations.checkTimeOverlap(day, "12:00", "16:00", listOf(a)))
        val b = entry("b", "08:00", "12:00:01", 0.0)
        assertNotNull(TrackerCalculations.checkTimeOverlap(day, "12:00", "16:00", listOf(b)))
        assertNotNull(TrackerCalculations.checkTimeOverlap(day, "07:00", "08:00:01", listOf(entry("c", "08:00", "12:00", 0.0))))
        assertNull(TrackerCalculations.checkTimeOverlap(day, "07:00", "08:00:00", listOf(entry("c", "08:00", "12:00", 0.0))))
    }

    @Test
    fun v12_oldEntriesGiveTheSameResults() {
        // minute data: identical to the 1.3.1 calculation
        val r = net("08:00", "16:20", 30.0)
        assertEquals(28200L, r.netSeconds)
        assertNull(r.pauseWarning)
        assertNotNull(TrackerCalculations.checkTimeOverlap(day, "11:59", "13:00", listOf(entry("a", "08:00", "12:00", 30.0))))
        assertNull(TrackerCalculations.checkTimeOverlap(day, "12:00", "13:00", listOf(entry("a", "08:00", "12:00", 30.0))))
        // an older entry stored with net hours rounded to two decimals still shows its stored value
        val old = WorkEntry("o", day, "08:00", "16:20", 30.0, 7.83, 7.83)
        val iz = IndustrialTime.entryIz(old, listOf(old))
        assertEquals(783L, iz.centi)
    }

    // ---- edge cases of the day logic ----

    @Test
    fun pureRemoteOrOfficeDayHasNoSplit() {
        val r1 = entry("r1", "08:00", "12:00", 0.0)
        val r2 = entry("r2", "13:00", "17:00:30", 0.0)
        val iz = IndustrialTime.entryIz(r1, listOf(r1, r2))
        assertNull(iz.remoteCenti); assertNull(iz.officeCenti)
        assertEquals(TimeExact.centiHours(14400 + 14430), iz.centi)
        val o = entry("o", "08:00", "16:00", 30.0, WorkLocations.OFFICE)
        assertNull(IndustrialTime.entryIz(o, listOf(o)).remoteCenti)
        // a mixed entry with the whole day remote is no mixed day
        val all = entry("m", "08:00", "16:00", 30.0, WorkLocations.MIXED, remoteSeconds = 27000)
        assertNull(IndustrialTime.entryIz(all, listOf(all)).remoteCenti)
        val none = entry("n", "08:00", "16:00", 30.0, WorkLocations.MIXED, remoteSeconds = 0)
        assertNull(IndustrialTime.entryIz(none, listOf(none)).remoteCenti)
    }

    @Test
    fun dayValueIsRoundedOnceNotTheSumOfRoundedEntries() {
        // 2 x 18 s: each entry rounds to 0.01, the day of 36 s also to 0.01 (not 0.02)
        val a = entry("a", "08:00:00", "08:00:18", 0.0)
        val b = entry("b", "09:00:00", "09:00:18", 0.0)
        assertEquals(1L, IndustrialTime.entryIz(a, listOf(a, b)).centi)
        assertEquals(1L, IndustrialTime.entryIz(b, listOf(a, b)).centi)
    }

    @Test
    fun firstEntryIsTheEarliestStartToTheSecond() {
        val late = entry("late", "08:00:01", "09:00", 0.0)
        val early = entry("early", "08:00", "08:00:01", 0.0)
        assertEquals(early, IndustrialTime.firstOfDay(listOf(late, early)))
        assertTrue(IndustrialTime.entryIz(early, listOf(late, early)).first)
        assertFalse(IndustrialTime.entryIz(late, listOf(late, early)).first)
        assertNull(IndustrialTime.firstOfDay(emptyList()))
        // an entry missing from the day list is counted with it
        val alone = IndustrialTime.entryIz(late, emptyList())
        assertTrue(alone.first); assertFalse(alone.multiple)
    }

    @Test
    fun remoteWithin18SecondsOfTheNetIsTheWholeDay() {
        // the 1.3.1 rule of entryRemoteSeconds stays: remote hours equal to the net within 18 s are the exact net time
        val e = entry("m", "08:00", "16:00", 0.0, WorkLocations.MIXED, remoteSeconds = 28782)
        assertEquals(28800L, TimeExact.entryRemoteSeconds(e))
        assertNull(IndustrialTime.entryIz(e, listOf(e)).remoteCenti)
    }

    @Test
    fun splitIsExactForManyRemoteOfficeCombinations() {
        for (remote in listOf(1L, 17L, 18L, 19L, 35L, 36L, 15318L, 15330L, 28781L)) {
            val e = entry("m", "08:00", "16:00", 0.0, WorkLocations.MIXED, remoteSeconds = remote)
            val iz = IndustrialTime.entryIz(e, listOf(e))
            assertEquals(800L, iz.centi)
            assertEquals(TimeExact.centiHours(remote), iz.remoteCenti)
            assertEquals(800L, iz.remoteCenti!! + iz.officeCenti!!)
        }
    }
}
