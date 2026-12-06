package com.remotework.tracker.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.remotework.tracker.BatchAnalysis
import com.remotework.tracker.BatchIssue
import com.remotework.tracker.BatchReport
import com.remotework.tracker.BatchSummary
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The dialog of the batch import on the device (release 1.3.5, invented reports). */
@RunWith(AndroidJUnit4::class)
class BatchImportDialogInstrumentedTest {

    @get:Rule
    val compose = createComposeRule()

    private val reports = listOf(
        BatchReport("Zeitnachweis_2026-07.pdf", 2026, 7, warnings = listOf(BatchIssue("non_working_day", "2026-07-11")),
            summary = BatchSummary(23, 25, 666_000, 266_400)),
        BatchReport("Zeitnachweis_2026-09.pdf", 2026, 9, summary = BatchSummary(11, 11, 320_400, 118_800)),
        BatchReport("Notiz.pdf", errors = listOf(BatchIssue("parse_failed"))),
    )

    private var imported: Pair<List<String>, Set<String>>? = null

    private fun show(lang: String) {
        compose.setContent {
            RemoteWorkTrackerTheme {
                BatchImportDialog(BatchAnalysis(reports), 3, lang, onDismiss = {}) { chosen, confirmed ->
                    imported = chosen.map { it.filename } to confirmed
                }
            }
        }
    }

    @Test
    fun aMonthWithWarningsIsImportedOnlyAfterItWasTicked() {
        show("de")
        compose.onNodeWithText("3 Dateien, 2 Monate, 34 Tage, 1 Fehler, 1 Warnungen").assertIsDisplayed()
        compose.onNodeWithTag("batch_select_0").assertIsOff()           // July: warning, not chosen
        compose.onNodeWithTag("batch_select_1").assertIsOn()            // September: OK, chosen
        compose.onNodeWithTag("batch_list").performScrollToNode(hasTestTag("batch_item_2"))
        compose.onNodeWithText("Fehler: wird nicht importiert").assertIsDisplayed()
        compose.onNodeWithTag("batch_import_button").performClick()
        assertEquals(listOf("Zeitnachweis_2026-09.pdf") to emptySet<String>(), imported)

        compose.onNodeWithTag("batch_select_0").performClick()          // "Trotz Warnung importieren" = confirmed
        compose.onNodeWithTag("batch_import_button").performClick()
        assertEquals(listOf("Zeitnachweis_2026-07.pdf", "Zeitnachweis_2026-09.pdf") to setOf("2026-07"), imported)
    }

    @Test
    fun nothingChosenNothingToImportInEnglish() {
        show("en")
        compose.onNodeWithText("Import selected months (1)").assertIsEnabled()
        compose.onNodeWithTag("batch_select_1").performClick()
        compose.onNodeWithText("Import selected months (0)").assertIsNotEnabled()
        compose.onNodeWithText("2026-07-11: booking on a weekend/holiday", substring = true).assertIsDisplayed()
    }
}
