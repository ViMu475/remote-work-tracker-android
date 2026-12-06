package com.remotework.tracker.android

import com.remotework.tracker.CheckFinding
import com.remotework.tracker.CheckLevel
import com.remotework.tracker.FlexBalance
import com.remotework.tracker.MonthCheck
import com.remotework.tracker.MonthData
import com.remotework.tracker.StatementCheck
import com.remotework.tracker.TrackerState
import com.remotework.tracker.WorkEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Texts and rows of the statement check on screen and in the report, and the about dialog. Invented values (2030). */
class StatementCheckUiTest {

    private fun red(date: String, code: String = StatementCheck.INCOMPLETE_BOOKING) =
        CheckFinding(date, CheckLevel.RED, code, "Gehen fehlt", "Clock-out missing")

    private fun yellow(date: String) =
        CheckFinding(date, CheckLevel.YELLOW, StatementCheck.AUTO_DELIMITED, "vom System automatisch geschlossen – Zeiten prüfen", "closed automatically by the system – check times")

    private fun entry(id: String, date: String) = WorkEntry(id, date, "08:00", "16:30", 30.0, 8.0, 8.0)

    private fun state(checks: Map<String, MonthCheck>, saldo: FlexBalance? = null) = TrackerState(
        aktuellerMonat = "Oktober", aktuellesJahr = 2030,
        currentMonthData = MonthData("Oktober", 2030, 40.0, 0.0, 0.0, 0.0, 0.0),
        currentQuartal = "Q4/2030", statementChecks = checks, gleitzeitSaldo = saldo
    )

    // --- day list ----------------------------------------------------------------------------------

    @Test
    fun flaggedDaysWithoutEntriesGetAPlaceholderRowInDateOrder() {
        val entries = listOf(entry("b", "2030-10-10"), entry("a", "2030-10-07"))
        val rows = dayListRows(entries, listOf(red("2030-10-08"), yellow("2030-10-10")))
        assertEquals(listOf("2030-10-10", "2030-10-08", "2030-10-07"), rows.map { it.date })
        assertTrue(rows[1] is DayRow.Placeholder)
        assertEquals(listOf(StatementCheck.AUTO_DELIMITED), rows[0].findings.map { it.code })
        assertTrue(rows[2].findings.isEmpty())
    }

    @Test
    fun theFindingsOfADayAreShownOnlyOnItsFirstEntry() {
        val entries = listOf(entry("a", "2030-10-08"), entry("b", "2030-10-08"))
        val rows = dayListRows(entries, listOf(yellow("2030-10-08")))
        assertEquals(2, rows.size)
        assertEquals(listOf(1, 0), rows.map { it.findings.size })
        assertTrue(rows.all { it is DayRow.Entry })
    }

    @Test
    fun withoutFindingsTheRowsAreTheEntries() {
        val entries = listOf(entry("a", "2030-10-08"))
        assertEquals(listOf(DayRow.Entry(entries[0], emptyList())), dayListRows(entries, emptyList()))
        assertTrue(dayListRows(emptyList(), emptyList()).isEmpty())
    }

    // --- flextime monitor notice --------------------------------------------------------------------

    @Test
    fun monitorCountsOpenRedDaysOfTheStatementMonth() {
        val check = MonthCheck(
            findings = listOf(red("2030-10-08"), red("2030-10-08", StatementCheck.SYSTEM_MESSAGE), red("2030-10-09"), red("2030-10-10"), yellow("2030-10-11")),
            acknowledged = setOf("2030-10-10|INCOMPLETE_BOOKING")
        )
        val s = state(mapOf("2030-10" to check, "2030-09" to MonthCheck(findings = listOf(red("2030-09-02")))), FlexBalance(total = 1.0, year = 2030, month = 10))
        assertEquals(2, incompleteDayCount(s))
        // without a balance the newest checked month counts
        assertEquals(2, incompleteDayCount(s.copy(gleitzeitSaldo = null)))
        assertEquals(0, incompleteDayCount(state(emptyMap())))
    }

    @Test
    fun monitorTextInBothLanguages() {
        assertEquals("Nachweis unvollständig: 3 Tage – Gleitzeit kann abweichen", incompleteMonitorText(3, "de"))
        assertEquals("Statement incomplete: 3 days – flextime may differ", incompleteMonitorText(3, "en"))
        assertEquals("Nachweis unvollständig: 1 Tag – Gleitzeit kann abweichen", incompleteMonitorText(1, "de"))
        assertEquals("Statement incomplete: 1 day – flextime may differ", incompleteMonitorText(1, "en"))
        assertNull(incompleteMonitorText(0, "de"))
    }

    // --- import dialog ------------------------------------------------------------------------------

    @Test
    fun importHeadingCountsRedDays() {
        val f = listOf(red("2030-10-08"), red("2030-10-08", StatementCheck.SYSTEM_MESSAGE), red("2030-10-09"), red("2030-10-31"), yellow("2030-10-11"))
        assertEquals("3 Tage unvollständig", importCheckHeading(f, "de"))
        assertEquals("3 days incomplete", importCheckHeading(f, "en"))
        assertEquals("1 Tag unvollständig", importCheckHeading(listOf(red("2030-10-08")), "de"))
        assertEquals("Notes on the statement", importCheckHeading(listOf(yellow("2030-10-11")), "en"))
        assertNull(importCheckHeading(emptyList(), "de"))
    }

    @Test
    fun importLineShowsDateAndReason() {
        assertTrue(findingLine(red("2030-10-08"), "de").endsWith("08.10.: Gehen fehlt"))
        assertTrue(findingLine(red("2030-10-08"), "en").endsWith(": Clock-out missing"))
    }

    // --- monthly report ------------------------------------------------------------------------------

    @Test
    fun reportHasTheOpenItemsSectionInGermanAndEnglish() {
        val f = listOf(yellow("2030-10-11"), red("2030-10-08"))
        assertEquals(
            listOf("Offene Punkte im Nachweis", "! 08.10.2030: Gehen fehlt", "? 11.10.2030: vom System automatisch geschlossen – Zeiten prüfen"),
            ReportTexts.openItems(f, "de")
        )
        assertEquals(
            listOf("Open items in the statement", "! 08/10/2030: Clock-out missing", "? 11/10/2030: closed automatically by the system – check times"),
            ReportTexts.openItems(f, "en")
        )
    }

    @Test
    fun reportHasNoOpenItemsSectionWithoutOpenFindings() {
        assertTrue(ReportTexts.openItems(emptyList(), "de").isEmpty())
        assertTrue(ReportTexts.openItems(emptyList(), "en").isEmpty())
    }

    // --- about the app --------------------------------------------------------------------------------

    @Test
    fun aboutTextsInGerman() {
        assertEquals("Über die App", t("about", "de"))
        assertEquals(
            listOf("Remote Work Tracker", "Version 1.3.0", "Autor: ViMu475", "Lizenz: MIT", "Kontakt: ${AboutInfo.CONTACT}"),
            aboutLines("de", "1.3.0")
        )
        assertEquals("Teilen", t("about_share", "de"))
        assertEquals("Datenschutzerklärung", t("about_privacy", "de"))
    }

    @Test
    fun aboutTextsInEnglish() {
        assertEquals("About the app", t("about", "en"))
        assertEquals(
            listOf("Remote Work Tracker", "Version 1.3.0", "Author: ViMu475", "License: MIT", "Contact: ${AboutInfo.CONTACT}"),
            aboutLines("en", "1.3.0")
        )
        assertEquals("Share", t("about_share", "en"))
        assertEquals("Privacy policy", t("about_privacy", "en"))
    }

    @Test
    fun aboutLinksPointToThePublicProject() {
        assertEquals("https://github.com/ViMu475", AboutInfo.PROJECT_URL)
        assertTrue(AboutInfo.PRIVACY_URL.startsWith("https://github.com/ViMu475/") && AboutInfo.PRIVACY_URL.endsWith("/PRIVACY.md"))
        assertTrue(AboutInfo.CONTACT.endsWith("@gmail.com"))
    }

    @Test
    fun manifestDoesNotRequestInternet() {
        assertFalse(File("src/main/AndroidManifest.xml").readText().contains("android.permission.INTERNET"))
    }

    @Test
    fun versionIs134() {
        val gradle = File("build.gradle.kts").readText()
        assertTrue(gradle.contains("versionCode = 10"))
        assertTrue(gradle.contains("versionName = \"1.3.4\""))
    }

    /**
     * The QR code drawable exists and is a valid QR grid: rasterising its path gives the three finder patterns
     * (7x7 squares with a 3x3 centre) at the corners inside the quiet zone.
     */
    @Test
    fun qrDrawableExistsAndHasTheThreeFinderPatterns() {
        val xml = File("src/main/res/drawable/qr_github.xml")
        assertTrue("QR drawable missing", xml.isFile)
        val text = xml.readText()
        assertTrue(text.contains("<vector"))
        val size = Regex("""android:viewportWidth="(\d+)"""").find(text)!!.groupValues[1].toInt()
        assertEquals(37, size)   // version 3 (29 modules) plus a quiet zone of 4 on each side
        val dark = Array(size) { BooleanArray(size) }
        val path = Regex("""#FF000000" android:pathData="([^"]+)"""").find(text)!!.groupValues[1]
        for (m in Regex("""M(\d+),(\d+)h(\d+)v1h-\d+z""").findAll(path)) {
            val (x, y, w) = m.destructured
            for (c in x.toInt() until x.toInt() + w.toInt()) dark[y.toInt()][c] = true
        }
        fun finderAt(r0: Int, c0: Int): Boolean = (0..6).all { r ->
            (0..6).all { c ->
                val expected = r == 0 || r == 6 || c == 0 || c == 6 || (r in 2..4 && c in 2..4)
                dark[r0 + r][c0 + c] == expected
            }
        }
        val q = 4
        assertTrue(finderAt(q, q))
        assertTrue(finderAt(q, size - q - 7))
        assertTrue(finderAt(size - q - 7, q))
        // the quiet zone stays white
        assertTrue((0 until size).all { !dark[0][it] && !dark[size - 1][it] && !dark[it][0] && !dark[it][size - 1] })
    }

    // --- regression: a flagged day card cut off its last line ("Checked") once the entry showed the decimal hours ----

    private fun flaggedDaySource(): String {
        val src = File("src/main/kotlin/com/remotework/tracker/android/StatementCheckUi.kt").readText()
        val start = src.indexOf("internal fun FlaggedDay(")
        assertTrue("FlaggedDay not found", start >= 0)
        val end = src.indexOf("\n}\n", start)
        return src.substring(start, end)
    }

    @Test
    fun theFlaggedDayDoesNotMeasureItsContentByIntrinsics() {
        // the decimal hours are a FlowRow; its intrinsic height is too low, so height(IntrinsicSize.Min) clipped the card
        val body = flaggedDaySource()
        assertFalse(body.contains("IntrinsicSize"))
        assertFalse(body.contains("fillMaxHeight"))
    }

    @Test
    fun theFlaggedDayStillDrawsItsColouredBarAndAllFindings() {
        val body = flaggedDaySource()
        assertTrue(body.contains("drawBehind"))
        assertTrue(body.contains("drawRect(bar"))
        assertTrue(body.contains("for (f in findings) FindingRow("))
        // without findings the content is shown as it is (no bar)
        assertTrue(body.contains("if (bar == null) { content(); return }"))
    }
}
