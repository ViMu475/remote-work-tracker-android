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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Feature screenshots (German, fictional demo data of [DemoData]). Not part of the normal test run: it only runs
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

    private fun shot(name: String) {
        compose.waitForIdle()
        Thread.sleep(1200)                                  // ripples, dialog fade-in, cursor
        shell("screencap -p $OUT_DIR/$name.png")
    }

    private val list get() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex))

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
        val demo = DemoData.build(repository)
        val monitor = FlexMonitor.compute(demo)!!
        assertEquals(41.5, monitor.current, 1e-9)
        assertEquals(listOf("2030-11-25", "2030-11-26", "2030-11-27", "2030-11-28", "2030-11-29"), monitor.plan.days.map { it.datum })
        val quarter3 = FinalReport.build(demo.monatlicheHistorie).quarters.single { it.quartal == "Q3/2030" }
        assertEquals(FinalReport.Rating.GOOD, quarter3.rating)
        repository.saveState(demo)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Remote Work Tracker").fetchSemanticsNodes().isNotEmpty() }

        // 1. overview: remote hours left, progress, month and quarter
        shot("01-uebersicht")

        // 2. the flextime monitor: red tile, notice to inform the supervisor
        alignTop(hasTestTag("flex_monitor"))
        shot("02-gleitzeit-ueberwachung")

        // 3. the plan for the rest of November, with the selector of one day open
        alignTop(hasText("So bleibst du am Monatsende", substring = true), marginDp = 4f)
        compose.onNodeWithTag("fmon_plan_2030-11-27").performClick()
        shot("03-plan")
        compose.onNode(hasText("Arbeiten") and hasAnyAncestor(isPopup())).performClick()   // same choice: closes the menu
        compose.waitForIdle()

        // 4. a new entry with the live preview (not saved)
        toTop()
        compose.onNodeWithContentDescription("Eintrag hinzufügen").performClick()
        compose.onNodeWithText("Datum (YYYY-MM-DD)").performTextReplacement("2030-11-25")
        compose.onNodeWithText("Start (HH:MM)").performTextReplacement("08:00")
        compose.onNodeWithText("Ende (HH:MM)").performTextReplacement("15:30")
        compose.onNodeWithText("Pause (Minuten)").performTextReplacement("30")
        compose.onNodeWithTag("location_mixed").performScrollTo().performClick()
        compose.onNodeWithTag("remote_hours").performTextReplacement("3")
        compose.onNodeWithTag("flex_preview").performScrollTo()
        shot("04-neuer-eintrag")
        compose.onNodeWithText("Abbrechen").performClick()
        compose.waitForIdle()

        // 5. the statement import preview of the fictional PDF
        list.performScrollToNode(hasText("PDF importieren"))
        compose.onNodeWithText("PDF importieren").performClick()
        pickDocument(STATEMENT_NAME)
        compose.waitUntil(20_000) { compose.onAllNodesWithText("Einträge gefunden", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("05-zeitnachweis-import")
        compose.onNodeWithText("Abbrechen").performClick()
        compose.waitForIdle()

        // 6. the flextime trend with the zones and the proposals
        toTop()
        compose.onNodeWithText("Gleitzeit-Verlauf").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("flex_scroll")).fetchSemanticsNodes().isNotEmpty() }
        shot("06-gleitzeit-verlauf")
        compose.onNodeWithText("Schließen").performClick()
        compose.waitForIdle()

        // 7. the day list with location badges and the edited import
        alignTop(hasText("Einträge (November 2030)"))
        shot("07-tageshistorie")

        // 8. the quarterly final report (Q3 2030 complete)
        list.performScrollToNode(hasText("Abschlussbericht"))
        compose.onNodeWithText("Abschlussbericht").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Q3/2030", substring = true).fetchSemanticsNodes().isNotEmpty() }
        // scroll the report so that the Q3 card starts at the top of the dialog
        val report = compose.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex))
        val q3 = compose.onNodeWithText("Q3/2030", substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        val dy = q3 - report.fetchSemanticsNode().boundsInRoot.top - 12 * density
        report.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dy) }
        shot("08-quartalsbericht")
        compose.onNodeWithText("Schließen").performClick()
        compose.waitForIdle()

        // 1 again in dark mode
        toTop()
        compose.onNodeWithContentDescription("Dunkelmodus").performClick()
        toTop()
        shot("01-uebersicht-dunkel")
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
        const val STATEMENT_NAME = "Zeitnachweis_20301101_20301130.pdf"
    }
}
