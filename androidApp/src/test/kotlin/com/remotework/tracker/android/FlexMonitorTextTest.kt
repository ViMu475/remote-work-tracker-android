package com.remotework.tracker.android

import com.remotework.tracker.EntryPreview
import com.remotework.tracker.FlexBalance
import com.remotework.tracker.FlexChangeKind
import com.remotework.tracker.FlexMonitor
import com.remotework.tracker.FlexMonitorResult
import com.remotework.tracker.MonthData
import com.remotework.tracker.TrackerState
import com.remotework.tracker.WorkEntry
import com.remotework.tracker.WorkLocations
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The texts of the flextime monitor and the entry feedback (invented round values, March 2026). */
class FlexMonitorTextTest {

    private val monday = LocalDate(2026, 3, 16)

    private fun state(total: Double, key: String = "2026-03-13", records: Map<String, List<WorkEntry>> = emptyMap(), previous: Double? = null) = TrackerState(
        aktuellerMonat = "März", aktuellesJahr = 2026, currentMonthData = MonthData("März", 2026, 40.0, 0.0, 0.0, 0.0, 0.0),
        currentQuartal = "Q1/2026", dailyRecords = records,
        gleitzeitSaldo = FlexBalance(previous = previous, total = total, year = 2026, month = 3, keyDate = key)
    )

    private fun monitor(s: TrackerState, today: LocalDate = monday): FlexMonitorResult = FlexMonitor.compute(s, today)!!

    private fun preview(after: Double, change: Double, counted: Boolean = true, kind: FlexChangeKind = FlexChangeKind.AFTER, basis: Double = 8.0, net: Double = 8.0) =
        EntryPreview(after - change, after, change, 40.0, net, counted, kind, basis)

    @Test
    fun aZeroChangeIsShownAsPlusMinusZero() {
        assertEquals("±0,00h", signedDelta(0.0, "de"))
        assertEquals("±0.00h", signedDelta(0.004, "en"))
        assertEquals("+2,00h", signedDelta(2.0, "de"))
        assertEquals("-3.50h", signedDelta(-3.5, "en"))
    }

    @Test
    fun thePreviewNamesTheReason() {
        assertEquals("Gleitzeit nach diesem Eintrag: +39,00h (±0,00h: 8,00 h eingetragen, Soll 8,00 h)", flexPreviewText(preview(39.0, 0.0), "de"))
        assertEquals(
            "Flextime after this entry: +35.50h (-3.50h: 6.50 h on the day, credited in the statement 10.00 h)",
            flexPreviewText(preview(35.5, -3.5, kind = FlexChangeKind.CORRECTION, basis = 10.0, net = 6.5), "en")
        )
        assertTrue(flexPreviewText(preview(30.0, 0.0, counted = false), "de").contains("Tag liegt im Nachweis, zählt nicht extra"))
    }

    @Test
    fun aboveTheLimitThePreviewSaysSoAndTheQuestionNamesTheSupervisor() {
        val p = preview(41.0, 2.0)
        assertTrue(isOverLimit(p))
        assertTrue(flexPreviewText(p, "de").endsWith("– über der Grenze von 40 h, bis Monatsende abbauen"))
        assertTrue(flexConfirmText(p, "de").contains("+41,00h"))
        assertTrue(flexConfirmText(p, "de").contains("Vorgesetzten (Teamleiter oder Abteilungsleiter)"))
        assertTrue(flexConfirmText(p, "en").contains("supervisor (team leader or head of department)"))
        assertFalse(isOverLimit(preview(40.0, 1.0)))
    }

    @Test
    fun theWarningIsDecidedOnTwoDecimals() {
        fun exact(plusSeconds: Long) = EntryPreview(39.0, 40.0, 1.0, 40.0, 8.0, true, FlexChangeKind.AFTER, 8.0,
            beforeSeconds = 39 * 3600L, afterSeconds = 40 * 3600L + plusSeconds)
        assertFalse(isOverLimit(exact(12)))
        assertFalse(isOverLimit(exact(17)))
        assertTrue(isOverLimit(exact(18)))
        assertTrue(isOverLimit(exact(36)))
        assertFalse(flexPreviewText(exact(12), "de").contains("über der Grenze"))
    }

    @Test
    fun afterSavingTheChangeAndTheNewBalanceAreNamed() {
        val after = monitor(state(32.0))
        assertEquals(" | Gleitzeit +2,00h → +32,00h (10,00 h eingetragen, Soll 8,00 h)", flexSavedNote(30.0, after, preview(32.0, 2.0, net = 10.0), "de"))
        assertEquals(" | Flextime ±0.00h → +32.00h", flexSavedNote(32.0, after, null, "en"))
        assertEquals("", flexSavedNote(null, after, null, "de"))
        assertEquals("", flexSavedNote(30.0, null, null, "de"))
    }

    @Test
    fun theNoticeAbove40HoursNamesTheSupervisor() {
        val notices = monitorNotices(monitor(state(42.0)), "de")
        assertEquals(
            "Deine Gleitzeit liegt 2,00 h über der Grenze von 40 h. Du musst deinen Vorgesetzten (Teamleiter oder Abteilungsleiter) informieren." to true,
            notices.first()
        )
        assertTrue(monitorNotices(monitor(state(42.0)), "en").first().first.contains("You must inform your supervisor (team leader or head of department)"))
        assertTrue(monitorNotices(monitor(state(40.0)), "de").none { it.first.contains("Vorgesetzten") })
    }

    @Test
    fun above60HoursTheCutOffIsNamed() {
        val texts = monitorNotices(monitor(state(62.0)), "de").map { it.first }
        assertTrue(texts.contains("Deine Gleitzeit liegt 2,00 h über 60 h. Was am Monatsende über 60 h liegt, wird gekappt und verfällt."))
    }

    @Test
    fun belowMinus40TheMissingHoursAreNamed() {
        val (text, red) = monitorNotices(monitor(state(-46.0)), "de").single { it.first.contains("−40") }
        assertFalse(red)
        assertEquals("Dein Saldo liegt mit -46,00h unter −40 h (gelb). Prüfe fehlende Buchungen (vergessenes Stempeln, Urlaub, Gleittage). " +
            "Um am Monatsende über −40 h zu liegen, fehlen 6,00 h, also 0,50 h pro offenem Arbeitstag mehr.", text)
        val (far, farRed) = monitorNotices(monitor(state(-80.0)), "en").single { it.first.contains("−60") }
        assertTrue(farRed)
        assertTrue(far.endsWith("You can no longer get above −40 h by the end of the month (40.00 h missing)."))
    }

    @Test
    fun unrecordedDaysShowTheFirstEightAndHowManyMore() {
        val days = (2..13).map { "2026-03-${it.toString().padStart(2, '0')}" }
        val text = unrecordedText(days, "de")
        assertTrue(text.startsWith("Noch nicht erfasst (02.03., 03.03., 04.03., 05.03., 06.03., 07.03., 08.03., 09.03. und 4 weitere)"))
        assertTrue(unrecordedText(days.take(2), "en").startsWith("Not recorded yet (03-02, 03-03)"))
    }

    @Test
    fun anOldStatementAndThePreviousMonthAreNamed() {
        val texts = monitorNotices(monitor(state(30.0, key = "2026-02-10", previous = 41.0)), "de").map { it.first }
        assertTrue(texts.contains("Ende Februar 2026 lag der Saldo bei +41,00h, über der Grenze von 40 h."))
        assertTrue(texts.any { it.startsWith("Dein letzter Nachweis reicht nur bis 10.02.2026 (34 Tage her).") })
    }

    @Test
    fun theBreakdownNamesTheParts() {
        val s = state(30.0, records = mapOf("2026-03-16" to listOf(WorkEntry("a", "2026-03-16", "08:00", "18:30", 30.0, 0.0, 10.0))))
        assertEquals("Nachweis (Stichtag 13.03.): +30,00h · seitdem erfasst: +2,00h", monitorBreakdown(monitor(s), "de"))
        assertEquals("Soll 8,00 h", changeBasisText(monitor(s).changes.single(), "de"))
    }

    @Test
    fun thePlanOffersWorkFlextimeDayAndLeave() {
        assertEquals(listOf("Arbeiten", "Gleittag", "Urlaub"), listOf(null, FlexMonitor.FLEX_DAY, FlexMonitor.LEAVE).map { freeKindText(it, "de") })
        assertEquals(listOf("Work", "Flextime day", "Leave"), listOf(null, FlexMonitor.FLEX_DAY, FlexMonitor.LEAVE).map { freeKindText(it, "en") })
        assertEquals("So bleibst du am Monatsende bei höchstens 40 h", t("fmon_plan_title", "de").format(numText(40.0, "de")))
    }

    @Test
    fun theListShowsLocationAndEditedImports() {
        fun e(remote: Double, total: Double, location: String? = null) = WorkEntry("x", "2026-03-09", "08:00", "16:30", 30.0, remote, total, location = location)
        assertEquals("🏠 Remote", locationBadgeText(e(8.0, 8.0), "de"))
        assertEquals("🏢 Büro", locationBadgeText(e(0.0, 8.0), "de"))
        assertEquals("🏠🏢 Mixed", locationBadgeText(e(3.0, 8.0), "en"))
        assertEquals("🏢 Office", locationBadgeText(e(8.0, 8.0, WorkLocations.OFFICE), "en"))
        assertEquals("bearbeitet", t("edited_badge", "de"))
    }

    @Test
    fun theEntryPreviewFollowsTheForm() {
        val s = state(39.0, key = "2026-03-10")
        val m = monitor(s, LocalDate(2026, 3, 15))
        val p = entryPreview(s, m, "2026-03-11", "08:00", "19:00", 45.0, null)!!
        assertEquals(2.0, p.change, 1e-9)                                   // 10.25 h, credited 10 h
        assertEquals(41.0, p.after, 1e-9)
        assertTrue(FlexMonitor.needsConfirmation(p))
        assertNull(entryPreview(s, m, "2026-03-11", "08:00", "kaputt", 30.0, null))
        assertNull(entryPreview(s, null, "2026-03-11", "08:00", "16:30", 30.0, null))
        assertNull(entryPreview(s, m, "2026-03-11", "08:00", "16:30", null, null))
    }

    @Test
    fun noPreviewForTimesTheRepositoryRejects() {
        // release 1.3.3: "08:00" to "08:00:00" is the same time (saving fails), so there is no preview either
        val s = state(39.0, key = "2026-03-10")
        val m = monitor(s, LocalDate(2026, 3, 15))
        assertNull(entryPreview(s, m, "2026-03-11", "08:00", "08:00:00", 0.0, null))
        assertNull(entryPreview(s, m, "2026-03-11", "08:00:00", "08:00", 0.0, null))
        assertNull(entryPreview(s, m, "2026-03-11", " 08:00", "08:00", 0.0, null))
        assertNull(entryPreview(s, m, "2026-03-11", "08:00", "08:00", 0.0, null))
        val p = entryPreview(s, m, "2026-03-11", "08:00", "08:00:01", 0.0, null)
        assertTrue(p != null)
    }

    @Test
    fun cardsShowHoursFromTheExactSeconds() {
        // release 1.3.3: 7:50 stored rounded as 7.83 h shows 7,83 (exact 7.8333); 08:06:17-17:21:42 - 60 min = 8,26
        val legacy = WorkEntry("l", "2026-03-09", "08:00", "15:50", 0.0, 7.83, 7.83)
        assertEquals("7,83", exactHoursText(com.remotework.tracker.TimeExact.entryNetSeconds(legacy), "de"))
        val exact = 29725.0 / 3600                         // 9:15:25 - 1:00:00
        val e = WorkEntry("e", "2026-03-09", "08:06:17", "17:21:42", 60.0, exact, exact)
        assertEquals("8,26", exactHoursText(com.remotework.tracker.TimeExact.entryNetSeconds(e), "de"))
        assertEquals("8.26", exactHoursText(com.remotework.tracker.TimeExact.entryRemoteSeconds(e), "en"))
        // 0.005 h boundary: 18 s rounds up (halves away from zero), 17 s down
        assertEquals("0,01", exactHoursText(18L, "de"))
        assertEquals("0,00", exactHoursText(17L, "de"))
        assertEquals("-0,01", exactHoursText(-18L, "de"))
    }
}
