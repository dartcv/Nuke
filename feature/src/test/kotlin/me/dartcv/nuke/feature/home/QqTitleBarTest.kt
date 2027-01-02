package me.dartcv.nuke.feature.home

import android.view.View
import android.view.ViewGroup
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.home.QqTitleBar.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QqTitleBarTest {
    private val scope = FakeScope().apply { showsDialogs = true }

    /** The colours are those of WeChat's bar, ours, and one of another page. */
    @Test fun theStatusBarFollowsThePage() {
        val (wechat, ours) = 0xFFEDEDED.toInt() to 0xFFEFF3FD.toInt()
        assertEquals(ours, QqTitleBar.statusColor(wechat, wechat, ours))
        assertEquals("fades while the list is pulled down", 0x80EFF3FD.toInt(), QqTitleBar.statusColor(0x80EDEDED.toInt(), wechat, ours))
        assertEquals("a chat is open", 0, QqTitleBar.statusColor(0, wechat, ours))
        assertEquals("another tab", wechat, QqTitleBar.statusColor(ours, ours, wechat))
        assertEquals("nothing to take back", 0xFF123456.toInt(), QqTitleBar.statusColor(0xFF123456.toInt(), ours, wechat))
    }

    /** As WeChat's bar: it takes taps itself, and has the title and two signs at the right. */
    @Test fun findsTheSignsOfWeChat() {
        val title = Part()
        val search = Part(Part(), isTapped = true)
        val plus = Part(Part(), isTapped = true)
        val signs = QqTitleBar.signsOf(Part(Part(Part(title, Part(search, plus), isTapped = true), isTapped = true)))
        assertEquals(listOf<View>(search, plus), signs)
        assertEquals("before WeChat has filled it", emptyList<View>(), QqTitleBar.signsOf(Part(Part())))
    }

    @Test fun theUserWritesAStatus() {
        scope.values[QqTitleBar.status] = Status.BUSY
        val named = with(QqTitleBar) { scope.about() }
        scope.values[QqTitleBar.text] = " Listening "
        assertEquals("Listening", with(QqTitleBar) { scope.about() })
        scope.values[QqTitleBar.text] = " "
        assertEquals(named, with(QqTitleBar) { scope.about() })
    }

    @Test fun aTapOnTheNameChangesTheStatus() {
        with(QqTitleBar) { scope.chooseStatus() }
        val dialog = scope.dialogs.single()
        assertEquals(Status.entries.size, dialog.items.size)
        dialog.answer(button = null, chosen = listOf(Status.INVISIBLE.ordinal))
        assertEquals(Status.INVISIBLE, scope.config[QqTitleBar.status])
        assertNull(Status.NONE.mark())
        assertNotEquals(null, Status.INVISIBLE.mark())
    }

    private class Part(private vararg val children: View, private val isTapped: Boolean = false) : ViewGroup(null) {
        override fun getChildCount() = children.size
        override fun getChildAt(index: Int) = children[index]
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = Unit
        override fun isClickable() = isTapped
        override fun hasOnClickListeners() = isTapped
    }
}
