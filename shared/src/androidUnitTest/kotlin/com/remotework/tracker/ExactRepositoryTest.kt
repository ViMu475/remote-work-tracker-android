package com.remotework.tracker

import android.content.Context
import android.content.SharedPreferences
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Exact calculation to the second in the repository (release 1.3.1): month totals, quota, quarter adjustment,
 * statement import, backups and data saved by older versions. All values are invented.
 * October 2025: 22 working days, 176 h, 40 % -> 70.4 h remote.
 */
class ExactRepositoryTest {
    private val store = mutableMapOf<String, String>()

    private val repo: TrackerRepository = run {
        val editor = mock(SharedPreferences.Editor::class.java)
        `when`(editor.putString(any(), any())).thenAnswer { store[it.arguments[0] as String] = it.arguments[1] as String; editor }
        `when`(editor.remove(any())).thenAnswer { store.remove(it.arguments[0] as String); editor }
        val prefs = mock(SharedPreferences::class.java)
        `when`(prefs.getString(any(), any())).thenAnswer { store[it.arguments[0] as String] }
        `when`(prefs.edit()).thenReturn(editor)
        val context = mock(Context::class.java)
        `when`(context.getSharedPreferences(any(), anyInt())).thenReturn(prefs)
        TrackerRepository(LocalStorage(context))
    }

    private val octoberDays = listOf(1, 2, 6, 7, 8, 9, 10, 13, 14, 15, 16, 17, 20, 21, 22, 23, 24, 27, 28, 29, 30, 31)
        .map { "2025-10-" + it.toString().padStart(2, '0') }

    private fun october(quote: Double = 40.0, history: List<MonthData> = emptyList()) = repo.recalculateMonthlyTotals(
        TrackerState(
            aktuellerMonat = "Oktober", aktuellesJahr = 2025,
            currentMonthData = MonthData("Oktober", 2025, quote, 176.0, 70.4, 0.0, 0.0),
            currentQuartal = "Q4/2025", monatlicheHistorie = history, individuelleQuoteProzent = quote
        )
    )

    private fun TrackerState.add(datum: String, start: String = "08:00", end: String = "16:20", pause: Double = 30.0,
                                 remote: Double? = null, location: String? = null): TrackerState =
        assertNotNull(repo.addWorkEntry(this, datum, start, end, pause, remote, location).state)

    @Test
    fun monthTotalsAreExactSeconds() {
        var s = october()
        for (d in octoberDays) s = s.add(d, location = WorkLocations.MIXED, remote = 3.2)
        val m = s.currentMonthData
        assertEquals(22 * 28200L, TimeExact.seconds(m.istArbeitszeitLaufend))
        assertEquals(TimeExact.hours(22 * 28200L), m.istArbeitszeitLaufend)
        // 22 x 3.2 h remote = exactly the limit of 70.4 h (adding Doubles gave 70.40000000000002, "over the quota")
        assertEquals(70.4, m.istRemoteStundenLaufend)
        assertEquals(70.4, m.maxRemoteStunden)
        assertEquals(40.0, m.tatsaechlicheRemoteQuote)
        assertTrue(!FinalReport.isOverQuota(m))
        assertEquals(70.4, repo.calculateMonthData(s, 2025, 10).istRemoteStundenLaufend)
    }

    @Test
    fun mixedDayRemoteHoursMayNotExceedTheNetTime() {
        val s = october()
        // 7 h 50 min net: 7.83 h remote fits (12 s less), 7.84 h does not
        assertNotNull(repo.addWorkEntry(s, "2025-10-01", "08:00", "16:20", 30.0, 7.83, WorkLocations.MIXED).state)
        assertNull(repo.addWorkEntry(s, "2025-10-01", "08:00", "16:20", 30.0, 7.84, WorkLocations.MIXED).state)
        // a break with a minute fraction
        val e = s.add("2025-10-02", pause = 7.5).dailyRecords.getValue("2025-10-02").single()
        assertEquals(8 * 3600L + 20 * 60 - 450, TimeExact.seconds(e.totalStundenHeute))
    }

    @Test
    fun quarterExactlyAtTheLimitRaisesTheQuote() {
        // October as saved by an older version: 70.4 h remote added up as 70.40000000000002
        val oct = MonthData("Oktober", 2025, 50.0, 176.0, 70.4, 70.40000000000002, 150.0, quartal = "Q4/2025")
        val nov = MonthData("November", 2025, 50.0, 160.0, 64.0, 64.0, 150.0, quartal = "Q4/2025")
        val dec = TrackerState(
            aktuellerMonat = "Dezember", aktuellesJahr = 2025,
            currentMonthData = MonthData("Dezember", 2025, 50.0, 156.0, 62.4, 62.4, 150.0),
            currentQuartal = "Q4/2025",
            dailyRecords = mapOf("2025-12-01" to listOf(WorkEntry("x", "2025-12-01", "08:00", "16:30", 30.0, 8.0, 8.0))),
            monatlicheHistorie = listOf(oct, nov), individuelleQuoteProzent = 50.0
        )
        val (closed, message) = repo.closeMonth(dec)
        // remote = limit over the quarter: not over the quota (the Double sum said "over" and lowered the quote to 40 %)
        assertEquals(60.0, closed.individuelleQuoteProzent)
        assertTrue(message!!.contains("60"))
    }

    /** Q4/2025 closed in December at quote 50 %: each month at its limit, December [plusSeconds] above it. */
    private fun closeQuarter(plusSeconds: Long, octoberPlus: Long = 0): Pair<TrackerState, String?> {
        fun h(hours: Double, plus: Long) = TimeExact.hours(TimeExact.seconds(hours) + plus)
        val oct = MonthData("Oktober", 2025, 50.0, 176.0, 70.4, h(70.4, octoberPlus), 150.0, quartal = "Q4/2025")
        val nov = MonthData("November", 2025, 50.0, 160.0, 64.0, 64.0, 150.0, quartal = "Q4/2025")
        val dec = TrackerState(
            aktuellerMonat = "Dezember", aktuellesJahr = 2025,
            currentMonthData = MonthData("Dezember", 2025, 50.0, 156.0, 62.4, h(62.4, plusSeconds), 150.0),
            currentQuartal = "Q4/2025",
            dailyRecords = mapOf("2025-12-01" to listOf(WorkEntry("x", "2025-12-01", "08:00", "16:30", 30.0, 8.0, 8.0))),
            monatlicheHistorie = listOf(oct, nov), individuelleQuoteProzent = 50.0
        )
        return repo.closeMonth(dec)
    }

    @Test
    fun quarterCloseDecidesOnTwoDecimalsAndTheFinalReportAgrees() {
        // 12 s / 17 s above the limit of the quarter: shown equal to the limit, not over -> the quote goes up
        for (plus in listOf(0L, 12L, 17L)) {
            val (closed, message) = closeQuarter(plus)
            assertEquals(60.0, closed.individuelleQuoteProzent, "+$plus s")
            assertTrue(message!!.contains("Neue Quote: 60"))
            val q = FinalReport.build(closed.monatlicheHistorie).quarters.single { it.quartal == "Q4/2025" }
            assertEquals(FinalReport.Rating.TIGHT, q.rating, "+$plus s")
            assertEquals(0, q.monthsOver)
        }
        // 18 s / 36 s above: 0.01 h over -> the quote goes down, the report says exceeded
        for (plus in listOf(18L, 36L)) {
            val (closed, message) = closeQuarter(plus)
            assertEquals(40.0, closed.individuelleQuoteProzent, "+$plus s")
            assertTrue(message!!.contains("über Quote"))
            val q = FinalReport.build(closed.monatlicheHistorie).quarters.single { it.quartal == "Q4/2025" }
            assertEquals(FinalReport.Rating.EXCEEDED, q.rating, "+$plus s")
            assertEquals(1, q.monthsOver)
        }
        // two months 12 s over each (neither month over): the quarter is 24 s = 0.01 h over -> exceeded on both sides
        val (closed, _) = closeQuarter(12, octoberPlus = 12)
        assertEquals(40.0, closed.individuelleQuoteProzent)
        val q = FinalReport.build(closed.monatlicheHistorie).quarters.single { it.quartal == "Q4/2025" }
        assertEquals(FinalReport.Rating.EXCEEDED, q.rating)
        assertEquals(0, q.monthsOver)
    }

    @Test
    fun breakRulesOfTheStatementInSeconds() {
        val pauses = TrackerCalculations.assignStatementBreaks(listOf("07:00" to "17:00"))
        assertEquals(listOf(45.0), pauses)
        val r = repo.importStatement(october(), listOf(ParsedWorkEntry("2025-10-01", "07:00", "17:00", pauses.single(), null, true)), null)
        val e = r.state.dailyRecords.getValue("2025-10-01").single()
        assertEquals(9 * 3600L + 15 * 60, TimeExact.seconds(e.totalStundenHeute))      // 10 h - 45 min
        assertEquals(e.totalStundenHeute, e.remoteStundenHeute)
    }

    @Test
    fun statementValuesWithTwoDecimalsAreTakenExactly() {
        val balance = FlexBalance(previous = 39.17, current = 2.33, total = 41.50, year = 2025, month = 10, keyDate = "2025-10-31",
            credited = mapOf("2025-10-01" to 7.83))
        val r = repo.importStatement(october(), listOf(ParsedWorkEntry("2025-10-01", "08:00", "16:20", 30.0, null, true)), balance)
        val saldo = assertNotNull(r.state.gleitzeitSaldo)
        assertEquals(149400L, TimeExact.seconds(saldo.total))
        assertEquals(41.5, saldo.total)
        assertEquals(7.83, saldo.credited["2025-10-01"])
        assertEquals(listOf(FlexEntry(2025, 10, 39.17, 2.33, 41.5)), r.state.gleitzeitVerlauf)
    }

    @Test
    fun carriedHoursSurviveABackupToTheSecond() {
        // 20 min carried from a closed month
        val saldo = FlexBalance(total = 10.0, year = 2025, month = 9, keyDate = "2025-09-30", carried = 1.0 / 3, carriedUntil = "2025-10-31")
        val restored = assertNotNull(repo.restoreState(repo.serializeState(october().copy(gleitzeitSaldo = saldo))).state)
        assertEquals(1200L, TimeExact.seconds(restored.gleitzeitSaldo!!.carried))      // was cut to 0.33 h (= 19 min 48 s)
    }

    /** A state as saved by version 1.2 (no location, no edited flag, no theme, hours as Doubles). */
    private val oldJson = """
        {
          "aktuellerMonat": "Oktober", "aktuellesJahr": 2025,
          "currentMonthData": {"monat": "Oktober", "jahr": 2025, "individuelleQuote": 40.0, "sollStundenGesamt": 176.0,
            "maxRemoteStunden": 70.4, "istRemoteStundenLaufend": 15.666666666666666, "istArbeitszeitLaufend": 15.666666666666666},
          "currentQuartal": "Q4/2025",
          "dailyRecords": {
            "2025-10-01": [{"id": "a", "datum": "2025-10-01", "startTime": "08:00", "endTime": "16:20", "pauseMinutes": 30.0,
              "remoteStundenHeute": 7.833333333333333, "totalStundenHeute": 7.833333333333333}],
            "2025-10-02": [{"id": "b", "datum": "2025-10-02", "startTime": "08:00", "endTime": "16:20", "pauseMinutes": 30.0,
              "remoteStundenHeute": 7.833333333333333, "totalStundenHeute": 7.833333333333333, "pauseWarning": null}]
          },
          "monatlicheHistorie": [{"monat": "September", "jahr": 2025, "individuelleQuote": 40.0, "sollStundenGesamt": 176.0,
            "maxRemoteStunden": 70.4, "istRemoteStundenLaufend": 70.40000000000002, "istArbeitszeitLaufend": 160.0, "quartal": "Q3/2025"}],
          "individuelleQuoteProzent": 40.0, "sollStundenProTag": 8.0, "language": "de", "darkMode": false,
          "gleitzeitSaldo": {"previous": 1.5, "current": 0.25, "total": 1.75, "year": 2025, "month": 9}
        }
    """.trimIndent()

    @Test
    fun dataOfOlderVersionsStillLoads() {
        store["tracker_state"] = oldJson
        val s = repo.loadState()
        assertEquals("Oktober", s.aktuellerMonat)
        assertEquals(2, s.dailyRecords.size)
        val e = s.dailyRecords.getValue("2025-10-01").single()
        assertEquals(28200L, TimeExact.seconds(e.totalStundenHeute))
        assertEquals(WorkLocations.REMOTE, WorkLocations.of(e))
        assertTrue(!FinalReport.isOverQuota(s.monatlicheHistorie.single()))
        assertEquals(1.75, s.gleitzeitSaldo!!.total)
        // the totals follow from the entries in seconds
        val totals = repo.recalculateMonthlyTotals(s).currentMonthData
        assertEquals(TimeExact.hours(2 * 28200L), totals.istArbeitszeitLaufend)
    }

    @Test
    fun hoursStoredRoundedToTwoDecimalsFollowTheTimes() {
        // a backup whose entries carry 7.83 h (rounded) for 08:00-16:20 with 30 min break: counted as 7 h 50 min
        val json = oldJson.replace("7.833333333333333", "7.83")
        val s = assertNotNull(repo.restoreState(json).state)
        assertEquals(TimeExact.hours(2 * 28200L), s.currentMonthData.istArbeitszeitLaufend)
        assertEquals(TimeExact.hours(2 * 28200L), s.currentMonthData.istRemoteStundenLaufend)
        // hours that really differ from the times (more than 18 s) stay as stored
        val other = assertNotNull(repo.restoreState(oldJson.replace("7.833333333333333", "5.0")).state)
        assertEquals(10.0, other.currentMonthData.istArbeitszeitLaufend)
    }

    @Test
    fun backupOfOlderVersionsStillRestores() {
        val r = repo.restoreState(oldJson)
        val s = assertNotNull(r.state, r.error)
        assertEquals(TimeExact.hours(2 * 28200L), s.currentMonthData.istArbeitszeitLaufend)
        assertEquals(TimeExact.hours(2 * 28200L), s.currentMonthData.istRemoteStundenLaufend)
        assertEquals(1.75, s.gleitzeitSaldo!!.total)
    }
}
