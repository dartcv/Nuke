package me.dartcv.nuke.feature.home

import android.view.MotionEvent
import android.view.View
import android.widget.ListView
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.query.defs.PlusMenuQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SidePanelTest {
    private val scope = FakeScope().apply { showsDialogs = true }

    @Test fun thePageGetsTheEntriesWithTheirPictures() {
        scope.values[SidePanel.entries] = setOf(Shortcut.SETTINGS, Shortcut.SCAN, Shortcut.MARK_READ)
        with(SidePanel) { scope.panel() }
        val content = scope.dialogs.single()
        assertEquals("this WeChat has no page to scan", listOf("mark_read", "settings"), content.panel!!.icons)
        assertEquals(2, content.items.size)
        content.answer(button = null, chosen = listOf(1))
        assertEquals(1, scope.settingsOpened)
    }

    @Test fun onlyAConversationIsOpened() {
        with(SidePanel) { scope.panel() }
        for (wrong in listOf(listOf("gh_news"), listOf("officialaccounts"), listOf("wxid_a", "wxid_b"))) {
            assertThrows(IllegalArgumentException::class.java) { scope.dialogs.single().answer(button = null, chosen = emptyList(), picked = wrong) }
        }
    }

    private val touch = mapOf<Query, Any>(
        ConversationListQueries.ClassicTouch to ListView::class.java.getMethod("onTouchEvent", MotionEvent::class.java),
        ConversationListQueries.RecyclerTouch to View::class.java.getMethod("onTouchEvent", MotionEvent::class.java),
    )

    @Test fun thePlusMenuOpensItOnlyIfTheUserWantsThat() {
        val scope = FakeScope(touch + PlusMenuTest.queries).apply { showsDialogs = true }
        with(SidePanel) { scope.install() }
        val kept = PlusMenuTest.Items("scan", "pay")
        val menu = PlusMenuTest.PlusMenu(kept)
        scope.call(PlusMenuTest.show, 0, receiver = menu)
        assertEquals("off at first", 2, menu.items!!.size())

        scope.values[SidePanel.plusMenu] = true
        scope.call(PlusMenuTest.show, 0, receiver = menu)
        assertEquals("without a restart", 3, menu.items!!.size())
        scope.call(PlusMenuTest.tap, null, null, 2, 0L, receiver = menu)
        scope.runPosted()
        assertNotNull(scope.dialogs.single().panel)
    }

    @Test fun theSwipeWorksInAWeChatWithAnotherMenu() {
        val scope = FakeScope(touch + (PlusMenuTest.queries - PlusMenuQueries.Hide))
        with(SidePanel) { scope.install() }
        assertEquals(emptyList<Throwable>(), scope.failures)
    }
}
