package me.dartcv.nuke.feature.home

import me.dartcv.nuke.feature.home.TabBar.Tab
import org.junit.Assert.assertEquals
import org.junit.Test

class TabBarTest {
    @Test fun hidesAllButTheFirst() {
        fun hidden(vararg tabs: Tab) = (0..3).filter { TabBar.isHidden(it, tabs.toSet()) }
        assertEquals(emptyList<Int>(), hidden())
        assertEquals(listOf(1, 3), hidden(Tab.CONTACTS, Tab.ME))
        assertEquals(listOf(1, 2, 3), hidden(*Tab.entries.toTypedArray()))
        assertEquals("not one of WeChat's tabs", false, TabBar.isHidden(null, Tab.entries.toSet()))
    }
}
