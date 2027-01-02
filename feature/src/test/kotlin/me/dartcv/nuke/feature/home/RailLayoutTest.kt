package me.dartcv.nuke.feature.home

import android.view.View.GONE
import android.view.View.INVISIBLE
import android.view.View.VISIBLE
import org.junit.Assert.assertEquals
import org.junit.Test

class RailLayoutTest {
    /** The pages of the four tabs are 1080 wide and side by side; that of the conversations is the first. */
    @Test fun theBarIsHiddenOnlyOverTheConversations() {
        assertEquals(listOf(true, true, false, false, false), listOf(0, 500, 600, 1080, 3240).map { RailLayout.isInFront(it, 0, 1080) })
        assertEquals("before the first layout", false, RailLayout.isInFront(0, 0, 0))
    }

    @Test fun onlyItsOwnHidingIsTakenBack() {
        assertEquals("WeChat shows it on many occasions", INVISIBLE, RailLayout.barVisibility(VISIBLE, hides = true, hidden = true))
        assertEquals("another tab", VISIBLE, RailLayout.barVisibility(INVISIBLE, hides = false, hidden = true))
        assertEquals("the tab of the user has none", GONE, RailLayout.barVisibility(GONE, hides = false, hidden = true))
        assertEquals(GONE, RailLayout.barVisibility(GONE, hides = true, hidden = true))
        assertEquals("not hidden here", INVISIBLE, RailLayout.barVisibility(INVISIBLE, hides = false, hidden = false))
    }
}
