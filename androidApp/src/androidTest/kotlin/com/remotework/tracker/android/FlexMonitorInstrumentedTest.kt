package com.remotework.tracker.android

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.remotework.tracker.FlexBalance
import com.remotework.tracker.LocalStorage
import com.remotework.tracker.MonthData
import com.remotework.tracker.TrackerRepository
import com.remotework.tracker.TrackerState
import com.remotework.tracker.WorkLocations
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The flextime monitor, the work location and the entry feedback on the emulator (fictional round values). */
@RunWith(AndroidJUnit4::class)
class FlexMonitorInstrumentedTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository = TrackerRepository(LocalStorage(context))
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun clearStore() {
        context.getSharedPreferences("remote_work_tracker", 0).edit().clear().commit()
    }

    @After
    fun closeActivity() {
        scenario?.close()
    }

    /** A statement of October 2025 up to Wednesday 1 October with [total] hours. */
    private fun seeded(total: Double = 42.0) = repository.recalculateMonthlyTotals(
        TrackerState(
            aktuellerMonat = "Oktober", aktuellesJahr = 2025,
            currentMonthData = MonthData("Oktober", 2025, 40.0, 0.0, 0.0, 0.0, 0.0), currentQuartal = "Q4/2025",
            gleitzeitSaldo = FlexBalance(total = total, year = 2025, month = 10, keyDate = "2025-10-01")
        )
    )

    private fun launch(seed: TrackerState?) {
        if (seed != null) repository.saveState(seed)
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    private fun stored() = repository.loadState()

    private fun scrollTo(text: String) {
        compose.scrollMainTo(hasText(text, substring = true))
    }

    private fun openForm(datum: String, start: String = "08:00", end: String = "16:30", pause: String = "30") {
        compose.onNodeWithContentDescription("Eintrag hinzufügen").performClick()
        compose.onNodeWithText("Datum (YYYY-MM-DD)").performTextReplacement(datum)
        compose.onNodeWithText("Start (HH:MM)").performTextReplacement(start)
        compose.onNodeWithText("Ende (HH:MM)").performTextReplacement(end)
        compose.onNodeWithText("Pause (Minuten)").performTextReplacement(pause)
    }

    @Test
    fun withoutAStatementTheMonitorSaysSo() {
        launch(null)
        compose.onNodeWithText("Noch kein Zeitnachweis geladen").assertExists()      // the tile of the overview
        compose.openTab(TAB_TREND)
        scrollTo("Gleitzeit-Überwachung")
        compose.onNodeWithTag("fmon_none").assertExists()
    }

    @Test
    fun aboveTheLimitTheMonitorAsksToInformTheSupervisor() {
        launch(seeded(42.0))
        // the overview tile: balance and traffic light in words
        compose.onNodeWithTag("tile_flex_value", useUnmergedTree = true).assertTextEquals("+42 h")
        compose.onNodeWithText("Rot · über der Grenze").assertExists()
        compose.openTab(TAB_TREND)
        scrollTo("Gleitzeit heute")
        compose.onNodeWithTag("fmon_current", useUnmergedTree = true).assertExists()
        assertTrue(compose.onAllNodesWithText("+42,00h", substring = true).fetchSemanticsNodes().isNotEmpty())
        scrollTo("Du musst deinen Vorgesetzten")
        compose.onNodeWithText("Du musst deinen Vorgesetzten (Teamleiter oder Abteilungsleiter) informieren", substring = true).assertExists()
    }

    @Test
    fun anOfficeDayIsStoredWithItsLocationAndThePreviewShowsTheBalance() {
        launch(seeded(30.0))
        openForm("2025-10-06")
        compose.onNodeWithTag("location_office").performScrollTo().performClick()
        compose.onNodeWithTag("flex_preview").performScrollTo()
        compose.onNodeWithText("Gleitzeit nach diesem Eintrag: +30,00h (±0,00h: 8,00 h eingetragen, Soll 8,00 h)").assertExists()
        compose.onNodeWithText("Speichern").performClick()
        compose.waitUntil(5_000) { stored().dailyRecords.isNotEmpty() }
        val e = stored().dailyRecords.getValue("2025-10-06").single()
        assertEquals(WorkLocations.OFFICE, e.location)
        assertEquals(0.0, e.remoteStundenHeute, 1e-9)
        assertEquals(WorkLocations.OFFICE, repository.loadLastLocation())
    }

    @Test
    fun anEntryThatTakesTheBalanceAboveTheLimitAsksFirst() {
        launch(seeded(39.0))
        openForm("2025-10-06", end = "19:00", pause = "45")                   // 10.25 h, credited 10 h: +2
        compose.onNodeWithText("Speichern").performClick()
        compose.onNodeWithText("Trotzdem speichern?", substring = true).assertExists()
        compose.onNodeWithTag("confirm_over").performClick()
        compose.waitUntil(5_000) { stored().dailyRecords.isNotEmpty() }
        assertEquals(1, stored().dailyRecords.getValue("2025-10-06").size)
    }

    @Test
    fun aPlanDayCanBeMarkedAsFlextimeDay() {
        launch(seeded(30.0))
        val today = java.time.LocalDate.now()
        // the plan exists for the current month only when the statement reaches into it; seed one from yesterday
        repository.saveState(seeded(30.0).copy(gleitzeitSaldo = FlexBalance(total = 30.0, year = today.year, month = today.monthValue, keyDate = today.minusDays(1).toString())))
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        val open = generateSequence(today) { it.plusDays(1) }.takeWhile { it.month == today.month }
            .firstOrNull { it.dayOfWeek.value <= 5 && !com.remotework.tracker.BavarianHolidays.isHoliday(it.toString()) && !(it.monthValue == 12 && it.dayOfMonth == 24) }
            ?: return                                                         // no working day left this month
        compose.openTab(TAB_TREND)
        compose.scrollMainTo(androidx.compose.ui.test.hasTestTag("fmon_plan_$open"))
        compose.onNodeWithTag("fmon_plan_$open").performClick()
        compose.onNodeWithText("Gleittag").performClick()
        compose.waitUntil(5_000) { stored().flexFreeDays.isNotEmpty() }
        assertEquals(mapOf(open.toString() to "flex_day"), stored().flexFreeDays)
    }
}
