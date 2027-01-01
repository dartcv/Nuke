package me.dartcv.nuke.feature.chat

import android.view.View
import android.widget.TextView
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.chat.FakeChat.Views
import me.dartcv.nuke.feature.chat.FakeChat.show
import me.dartcv.nuke.feature.message.MessageMenuStandIn
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.host.service.StoredMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageDetailsTest {
    /** The time that WeChat has written, or not, before the module sees the row. */
    private class Time(private var state: Int) : TextView(null) {
        override fun getVisibility() = state
        override fun setVisibility(visibility: Int) = Unit.also { state = visibility }
    }

    private val menu = MessageMenuStandIn()
    private val scope = FakeScope(FakeChat.queries + menu.results)
    private val message = TableMessage(field_createTime = 1_700_000_000_000, field_talker = "1@chatroom", field_content = "wxid_b:\nhi", field_msgId = 7, field_msgSvrId = 70)

    private fun shownAfter(state: Int, message: TableMessage = this.message): Boolean =
        Time(state).also { scope.show(message, Views(timeTV = it)) }.visibility == View.VISIBLE

    @Test fun showsTheTimeOfEveryMessageOrOnlyWhereWeChatDoes() {
        scope.install(MessageDetails)
        assertTrue(shownAfter(View.GONE))
        // A line that has not been sent yet, or one of WeChat's own.
        assertEquals(false, shownAfter(View.GONE, TableMessage(field_createTime = 0)))
        scope.change(MessageDetails.everyMessage, false)
        assertEquals(false, shownAfter(View.GONE))
        assertTrue(shownAfter(View.VISIBLE))
    }

    @Test fun writesWhatTheOptionsSay() {
        val stored = StoredMessage(message)
        assertEquals("2023", MessageDetails.lineOf(stored, "yyyy", withIds = false))
        assertEquals("2023\n1 · 7 · 70", MessageDetails.lineOf(stored, "yyyy", withIds = true))
        // No format: the usual one.
        assertEquals(19, MessageDetails.lineOf(stored, "nope", withIds = false).length)
    }

    @Test fun showsWhatIsStoredFromTheMenu() {
        scope.showsDialogs = true
        scope.install(MessageDetails)
        menu.tap(scope, menu.open(scope, message).last())
        val values = scope.dialogs.single().sections.flatMap { it.rows }.map { it.value }
        assertTrue(values.toString(), values.containsAll(listOf("wxid_b", "1@chatroom", "7", "70", "hi")))
    }
}
