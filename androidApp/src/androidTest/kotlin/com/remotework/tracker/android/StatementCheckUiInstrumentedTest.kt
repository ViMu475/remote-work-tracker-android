package com.remotework.tracker.android

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.remotework.tracker.CheckFinding
import com.remotework.tracker.CheckLevel
import com.remotework.tracker.LocalStorage
import com.remotework.tracker.MonthCheck
import com.remotework.tracker.MonthData
import com.remotework.tracker.StatementCheck
import com.remotework.tracker.TrackerRepository
import com.remotework.tracker.TrackerState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Flagged days, the "Geprüft" action, the about dialog and the English final report on the emulator (invented data). */
@RunWith(AndroidJUnit4::class)
class StatementCheckUiInstrumentedTest {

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

    private val missing = CheckFinding("2030-10-08", CheckLevel.RED, StatementCheck.NO_BOOKING, "keine Arbeitszeit gebucht", "no working time booked")

    private fun seeded(): TrackerState {
        val base = repository.recalculateMonthlyTotals(
            TrackerState(
                aktuellerMonat = "Oktober", aktuellesJahr = 2030,
                currentMonthData = MonthData("Oktober", 2030, 40.0, 0.0, 0.0, 0.0, 0.0),
                currentQuartal = "Q4/2030",
                statementChecks = mapOf("2030-10" to MonthCheck(findings = listOf(missing))),
                monatlicheHistorie = listOf(MonthData("Oktober", 2030, 40.0, 176.0, 70.4, 60.0, 170.0, quartal = "Q4/2030"))
            )
        )
        return repository.addWorkEntry(base, "2030-10-07", "08:00", "16:30", 30.0, null).state!!
    }

    private fun launch(seed: TrackerState) {
        repository.saveState(seed)
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @Test
    fun aFlaggedDayWithoutEntryIsListedAndCanBeMarkedAsChecked() {
        launch(seeded())
        compose.openTab(TAB_ENTRIES)
        compose.scrollMainTo(hasTestTag("placeholder_2030-10-08"))
        compose.onNodeWithText("keine Arbeitszeit gebucht").assertIsDisplayed()
        compose.onNodeWithText("Kein Eintrag").assertIsDisplayed()
        compose.onNodeWithText("Geprüft").performClick()
        compose.waitForIdle()
        assertEquals(setOf("2030-10-08|NO_BOOKING"), repository.loadState().statementChecks.getValue("2030-10").acknowledged)
        compose.onNodeWithText("Geprüft ✓").assertIsDisplayed()
    }

    @Test
    fun theFlextimeMonitorNamesTheIncompleteStatement() {
        launch(seeded())
        compose.openTab(TAB_TREND)
        compose.scrollMainTo(hasTestTag("fmon_statement_incomplete"))
        compose.onNodeWithText("Nachweis unvollständig: 1 Tag – Gleitzeit kann abweichen", substring = true).assertIsDisplayed()
    }

    @Test
    fun theOverviewShowsTheOpenPointAndARedDayChip() {
        launch(seeded())
        compose.onNodeWithTag("day_2030-10-08").assertContentDescriptionContains("unvollständig", substring = true)
        compose.scrollMainTo(hasTestTag("open_2030-10-08_${StatementCheck.NO_BOOKING}"))
        compose.onNodeWithText("Offene Punkte · 1").assertIsDisplayed()
        compose.onNodeWithText("Geprüft").performClick()
        compose.waitUntil(5_000) { repository.loadState().statementChecks.getValue("2030-10").acknowledged.isNotEmpty() }
        compose.onNodeWithText("Offene Punkte · 0").assertExists()
        compose.onNode(isMainList).performScrollToIndex(0)                    // back to the top (the strip stays above the list)
        compose.waitForIdle()
        // no longer red: "Kein Eintrag", or "noch offen" while the test device's date is before October 2030
        compose.onNodeWithTag("day_2030-10-08").assert(!hasContentDescription("unvollständig", substring = true))
    }

    @Test
    fun theAboutDialogIsAlsoReachableFromTheSettings() {
        launch(seeded())
        compose.menu("menu_settings")
        compose.onNodeWithTag("about_button").performScrollTo().performClick()
        compose.onNodeWithText("Autor: ViMu475").assertIsDisplayed()
    }

    @Test
    fun aboutDialogShowsAuthorVersionAndQrCode() {
        launch(seeded())
        compose.menu("menu_about")
        compose.onNodeWithText("Über die App").assertIsDisplayed()
        compose.onNodeWithText("Autor: ViMu475").assertIsDisplayed()
        compose.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        compose.onNodeWithTag("about_qr").assertIsDisplayed()
    }

    /** Regression: the English column "Remote" wrapped as "Remot / e" next to a long value. */
    @Test
    fun englishFinalReportKeepsRemoteOnOneLine() {
        launch(seeded())
        compose.menu("menu_language")
        compose.openTab(TAB_REPORTS)
        compose.scrollMainTo(androidx.compose.ui.test.hasText("Final Report"))
        compose.onNodeWithText("Final Report").performClick()
        val nodes = compose.onAllNodesWithText("Remote", useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("no Remote label found", nodes.isNotEmpty())
        for (node in nodes) {
            val layouts = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            assertTrue(layouts.isNotEmpty())
            assertEquals("Remote must stay on one line", 1, layouts[0].lineCount)
        }
    }
}
