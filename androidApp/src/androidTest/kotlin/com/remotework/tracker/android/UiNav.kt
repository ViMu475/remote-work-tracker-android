package com.remotework.tracker.android

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode

/**
 * Navigation helpers for the UI tests (1.3.0 dashboard): four tabs in the bottom bar (each a list tagged
 * "screen_<tab>"), the data actions, settings, language and About in the overflow menu of the top bar.
 */
internal val isMainList = SemanticsMatcher("main list") {
    it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("screen_") == true
}

internal fun ComposeTestRule.scrollMainTo(matcher: SemanticsMatcher) {
    onNode(isMainList).performScrollToNode(matcher)
}

/** [tab] is one of TAB_OVERVIEW, TAB_ENTRIES, TAB_TREND, TAB_REPORTS. */
internal fun ComposeTestRule.openTab(tab: String) {
    onNodeWithTag("tab_$tab").performClick()
    waitForIdle()
}

/** Opens the overflow menu and taps the item tagged [tag] (menu_settings, menu_language, menu_about, menu_pdf_import, ...). */
internal fun ComposeTestRule.menu(tag: String) {
    onNodeWithTag("more_menu").performClick()
    waitForIdle()
    onNodeWithTag(tag).performClick()
    waitForIdle()
}
