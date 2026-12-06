package com.remotework.tracker.android

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The overview tab shows a plain 2 x 2 grid of equal squares (like the desktop sidebar). The earlier Material
 * "dashboard" icon (rectangles of different size turned around the centre) could be read as an offensive symbol and
 * must not come back.
 */
class OverviewIconTest {
    private val square = Regex("""M(\d+),(\d+)v8h8[Vv]-?\d+H\d+z""")

    @Test
    fun theIconIsFourEqualSquaresInASymmetricGrid() {
        val outer = square.findAll(OVERVIEW_ICON_PATH).map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }.toSet()
        assertEquals(setOf(3 to 3, 13 to 3, 3 to 13, 13 to 13), outer)
        // symmetric: mirrored on both axes of the 24 x 24 box (x -> 24 - x - 8) the same four squares
        assertEquals(outer, outer.map { (x, y) -> 16 - x to y }.toSet())
        assertEquals(outer, outer.map { (x, y) -> x to 16 - y }.toSet())
    }

    @Test
    fun theOldDashboardIconIsNotUsedAnywhere() {
        val oldPath = "M3,13h8L11,3L3,3v10z"
        val sources = File("src/main").walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }.toList()
        assertTrue("sources not found from ${File(".").absolutePath}", sources.isNotEmpty())
        for (f in sources) {
            val text = f.readText()
            assertFalse("old dashboard icon in ${f.path}", oldPath in text)
            assertFalse("Material dashboard icon in ${f.path}", "Icons.Default.Dashboard" in text || "Icons.Filled.Dashboard" in text)
        }
    }
}
