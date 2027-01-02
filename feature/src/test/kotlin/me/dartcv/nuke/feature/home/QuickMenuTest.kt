package me.dartcv.nuke.feature.home

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickMenuTest {
    /** The page between the title and the tabs. */
    private val page = Area(0, 200, 1080, 2000)

    private fun place(left: Int, top: Int, width: Int = 400, height: Int = 900) =
        placeMenu(Area(left, top, left + 150, top + 150), page, width, height, gap = 10)

    @Test fun goesAboveTheButtonAndInLineWithIt() {
        assertEquals(MenuPlace(650, 790, 900, isAbove = true), place(900, 1700))
        assertEquals("at the left it starts where the button does", MenuPlace(30, 790, 900, isAbove = true), place(30, 1700))
    }

    @Test fun goesBelowAButtonNearTheTop() =
        assertEquals(MenuPlace(650, 410, 900, isAbove = false), place(900, 250))

    @Test fun whatDoesNotFitIsForScrolling() {
        assertEquals("more room below", MenuPlace(650, 1160, 840, isAbove = false), place(900, 1000, height = 1500))
        assertEquals("more room above", MenuPlace(650, 200, 890, isAbove = true), place(900, 1100, height = 1500))
    }

    @Test fun staysOnThePage() {
        assertEquals(0, place(900, 1700, width = 1200).left)
        assertEquals("a name may be longer than the room at the side", 30, place(30, 1700, width = 1000).left)
        assertEquals(0, place(300, 1700, width = 1080).left)
    }
}
