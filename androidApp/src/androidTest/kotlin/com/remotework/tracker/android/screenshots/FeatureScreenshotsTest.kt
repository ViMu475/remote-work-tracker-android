package com.remotework.tracker.android.screenshots

import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.remotework.tracker.FinalReport
import com.remotework.tracker.FlexMonitor
import com.remotework.tracker.LocalStorage
import com.remotework.tracker.TrackerRepository
import com.remotework.tracker.android.MainActivity
import com.remotework.tracker.android.TAB_ENTRIES
import com.remotework.tracker.android.TAB_OVERVIEW
import com.remotework.tracker.android.TAB_REPORTS
import com.remotework.tracker.android.TAB_TREND
import com.remotework.tracker.android.isMainList
import com.remotework.tracker.android.menu
import com.remotework.tracker.android.openTab
import com.remotework.tracker.android.t
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Feature screenshots (fictional demo data of [DemoData]) in German (Google Play) or, with the argument
 * `featureScreenshotsLang=en`, in English (README). Not part of the normal test run: it only runs
 * with the instrumentation argument `featureScreenshots=true` on an emulator whose clock shows Monday 25.11.2030,
 * see tools/screenshots/android_feature_screenshots.sh, which also prepares the status bar, the keyboard and the
 * statement PDF and pulls the images. The PNGs are written by `screencap` (shell user) to [OUT_DIR].
 */
@RunWith(AndroidJUnit4::class)
class FeatureScreenshotsTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val repository = TrackerRepository(LocalStorage(context))
    private var scenario: ActivityScenario<MainActivity>? = null
    /** App language of the shots: instrumentation argument `featureScreenshotsLang` (de or en, default de). */
    private val lang = InstrumentationRegistry.getArguments().getString("featureScreenshotsLang")?.takeIf { it == "en" } ?: "de"
    private val density get() = context.resources.displayMetrics.density

    @Before
    fun setUp() {
        assumeTrue("feature screenshots only on request", InstrumentationRegistry.getArguments().getString("featureScreenshots") == "true")
        assertEquals("the emulator clock must show the demo day", DemoData.TODAY, LocalDate.now())
        context.getSharedPreferences("remote_work_tracker", 0).edit().clear().commit()
        shell("rm -rf $OUT_DIR")
        shell("mkdir -p $OUT_DIR")
    }

    @After
    fun tearDown() {
        scenario?.close()
    }

    private fun shell(command: String): String =
        instrumentation.uiAutomation.executeShellCommand(command).let { pfd ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().toString(Charsets.UTF_8) }
        }

    private fun shot(key: String) {
        compose.waitForIdle()
        Thread.sleep(1200)                                  // ripples, dialog fade-in, cursor
        val name = (if (lang == "en") NAMES_EN else NAMES_DE).getValue(key)
        shell("screencap -p $OUT_DIR/$name.png")
    }

    /** The list of the tab on screen (the week strip of the overview is a second, horizontal list). */
    private val list get() = compose.onNode(isMainList)

    /** Scrolls the main list so that the node matching [matcher] starts [marginDp] below the top of the list. */
    private fun alignTop(matcher: SemanticsMatcher, marginDp: Float = 8f) {
        list.performScrollToNode(matcher)
        compose.waitForIdle()
        val target = compose.onNode(matcher, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val top = list.fetchSemanticsNode().boundsInRoot.top
        val dy = target.top - top - marginDp * density
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dy) }
        compose.waitForIdle()
    }

    private fun toTop() {
        list.performScrollToIndex(0)
        compose.waitForIdle()
    }

    @Test
    fun featureScreenshots() {
        // explicitly light (the app follows the system otherwise); the EN/DE setting of the app
        val demo = DemoData.build(repository).copy(language = lang, themeMode = "light")
        val monitor = FlexMonitor.compute(demo)!!
        assertEquals(41.5, monitor.current, 1e-9)
        assertEquals(listOf("2030-11-25", "2030-11-26", "2030-11-27", "2030-11-28", "2030-11-29"), monitor.plan.days.map { it.datum })
        val quarter3 = FinalReport.build(demo.monatlicheHistorie).quarters.single { it.quartal == "Q3/2030" }
        assertEquals(FinalReport.Rating.GOOD, quarter3.rating)
        repository.saveState(demo)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("tab_$TAB_OVERVIEW")).fetchSemanticsNodes().isNotEmpty() }

        // 1. overview: week strip, flextime tile with sparkline, quota ring, open points, latest entries
        shot("overview")

        // 2. the day list of the month with the findings, location badges and the edited import
        compose.openTab(TAB_ENTRIES)
        shot("days")

        // 3. the flextime monitor: red tile, notice to inform the supervisor
        compose.openTab(TAB_TREND)
        shot("monitor")

        // 4. the plan for the rest of November, with the selector of one day open
        alignTop(hasText(t("fmon_plan_title", lang).substringBefore("%"), substring = true), marginDp = 4f)
        compose.onNodeWithTag("fmon_plan_2030-11-27").performClick()
        shot("plan")
        compose.onNode(hasText(t("fmon_kind_work", lang)) and hasAnyAncestor(isPopup())).performClick()   // same choice: closes the menu
        compose.waitForIdle()

        // 5. the flextime trend with the zones (proposals below)
        alignTop(hasTestTag("flex_trend"))
        shot("trend")

        // 6. a new entry with the live preview (not saved)
        compose.openTab(TAB_OVERVIEW)
        compose.onNodeWithContentDescription(t("add_entry", lang)).performClick()
        compose.onNodeWithText(t("date_label", lang)).performTextReplacement("2030-11-25")
        compose.onNodeWithText(t("start_label", lang)).performTextReplacement("08:00")
        compose.onNodeWithText(t("end_label", lang)).performTextReplacement("15:30")
        compose.onNodeWithText(t("pause_label", lang)).performTextReplacement("30")
        compose.onNodeWithTag("location_mixed").performScrollTo().performClick()
        compose.onNodeWithTag("remote_hours").performTextReplacement("3")
        compose.onNodeWithTag("flex_preview").performScrollTo()
        shot("entry")
        compose.onNodeWithText(t("cancel", lang)).performClick()
        compose.waitForIdle()

        // 7. the statement import preview of the fictional PDF (from the overflow menu)
        compose.menu("menu_pdf_import")
        pickDocument(STATEMENT_NAME)
        compose.waitUntil(20_000) { compose.onAllNodesWithText(t("entries_found", lang), substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("import")
        compose.onNodeWithText(t("cancel", lang)).performClick()
        compose.waitForIdle()

        // 8. the reports tab: month, remote hours, export, history
        compose.openTab(TAB_REPORTS)
        shot("reports")

        // 9. the quarterly final report (Q3 2030 complete)
        list.performScrollToNode(hasText(t("final_report", lang)))
        compose.onNodeWithText(t("final_report", lang)).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Q3/2030", substring = true).fetchSemanticsNodes().isNotEmpty() }
        // scroll the report so that the Q3 card starts at the top of the dialog
        val report = compose.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex))
        val q3 = compose.onNodeWithText("Q3/2030", substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        val dy = q3 - report.fetchSemanticsNode().boundsInRoot.top - 12 * density
        report.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dy) }
        shot("report")
        compose.onNodeWithText(t("close", lang)).performClick()
        compose.waitForIdle()

        // 10. about the app (overflow menu)
        compose.menu("menu_about")
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("about_qr")).fetchSemanticsNodes().isNotEmpty() }
        shot("about")
        compose.onNodeWithText(t("close", lang)).performClick()
        compose.waitForIdle()

        // 1 again in dark mode (chosen in the settings)
        compose.openTab(TAB_OVERVIEW)
        compose.menu("menu_settings")
        compose.onNodeWithTag("theme_dark").performScrollTo().performClick()
        compose.onAllNodesWithText(t("save", lang)).onLast().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("theme_dark")).fetchSemanticsNodes().isEmpty() }
        toTop()
        shot("overviewDark")
    }

    // ---- the system file picker (DocumentsUI), driven through the accessibility tree ----

    /** The node whose text (or with [byDescription] its content description) is exactly one of [texts]. */
    private fun findNode(texts: List<String>, byDescription: Boolean = false): AccessibilityNodeInfo? {
        val roots = instrumentation.uiAutomation.windows.mapNotNull { it.root } +
            listOfNotNull(instrumentation.uiAutomation.rootInActiveWindow)
        for (root in roots) for (text in texts) {
            root.findAccessibilityNodeInfosByText(text).firstOrNull {
                (if (byDescription) it.contentDescription else it.text)?.toString() == text
            }?.let { return it }
        }
        return null
    }

    /** Taps the middle of [node] (a list row of the picker is not clickable itself, its preview icon is). */
    private fun click(node: AccessibilityNodeInfo) {
        val r = android.graphics.Rect().also { node.getBoundsInScreen(it) }
        shell("input tap ${r.centerX()} ${r.centerY()}")
    }

    private fun waitFor(timeoutMs: Long, find: () -> AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            find()?.let { return it }
            Thread.sleep(300)
        }
        return null
    }

    /** Picks [fileName] in the system picker: from the list shown first, otherwise from the Downloads root. */
    private fun pickDocument(fileName: String) {
        val file = waitFor(4_000) { findNode(listOf(fileName)) } ?: run {
            val roots = waitFor(5_000) { findNode(listOf("Show roots", "Stammverzeichnisse anzeigen"), byDescription = true) }
                ?: error("file picker without roots button")
            click(roots)
            Thread.sleep(1500)                             // the drawer slides in
            val downloads = waitFor(5_000) { findNode(listOf("Downloads")) } ?: error("no Downloads root in the file picker")
            click(downloads)
            Thread.sleep(1500)
            waitFor(8_000) { findNode(listOf(fileName)) } ?: error("$fileName not in the file picker")
        }
        click(file)
    }

    companion object {
        const val OUT_DIR = "/data/local/tmp/rw-feature-shots"
        val NAMES_DE = mapOf(
            "overview" to "01-uebersicht", "overviewDark" to "01-uebersicht-dunkel", "monitor" to "02-gleitzeit-ueberwachung",
            "plan" to "03-plan", "entry" to "04-neuer-eintrag", "import" to "05-zeitnachweis-import",
            "trend" to "06-gleitzeit-verlauf", "days" to "07-eintraege", "reports" to "08-berichte",
            "report" to "09-quartalsbericht", "about" to "10-ueber-die-app"
        )
        val NAMES_EN = mapOf(
            "overview" to "01-overview", "overviewDark" to "01-overview-dark", "monitor" to "02-flextime-monitor",
            "plan" to "03-plan", "entry" to "04-new-entry", "import" to "05-statement-import",
            "trend" to "06-flextime-trend", "days" to "07-entries", "reports" to "08-reports",
            "report" to "09-quarter-report", "about" to "10-about"
        )
        const val STATEMENT_NAME = "Zeitnachweis_20301101_20301130.pdf"
    }
}
