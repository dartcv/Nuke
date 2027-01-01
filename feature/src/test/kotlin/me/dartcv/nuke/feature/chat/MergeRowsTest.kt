package me.dartcv.nuke.feature.chat

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.chat.FakeChat.Views
import me.dartcv.nuke.feature.chat.FakeChat.show
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.host.service.StoredMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MergeRowsTest {
    private class Frame : View(null) {
        var state = VISIBLE
        override fun getVisibility() = state
        override fun setVisibility(visibility: Int) = Unit.also { state = visibility }
    }

    private class Time(private val state: Int) : TextView(null) {
        override fun getVisibility() = state
    }

    private class Row(private val views: Views) : ViewGroup(null) {
        var upper = 4
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = Unit
        override fun getTag() = views
        override fun getPaddingTop() = upper
        override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) = Unit.also { upper = top }
    }

    private val first = TableMessage(field_msgId = 1)
    private val second = TableMessage(field_msgId = 2)
    private val scope = FakeScope(FakeChat.queries).also { with(MergeRows) { it.installWith { 6 } } }

    private fun continues(message: TableMessage, above: TableMessage?) = MergeRows.continues(StoredMessage(message), above?.let(::StoredMessage))

    @Test fun whatOnePersonSendsBelongsTogether() {
        fun inGroup(sender: String, own: Int = 0) = TableMessage(field_talker = "1@chatroom", field_content = "$sender:\nHi", field_isSend = own)
        assertTrue(continues(second, first))
        assertFalse(continues(second, null))
        assertFalse(continues(second, TableMessage(field_isSend = 1)))
        assertFalse(continues(second, TableMessage(field_type = StoredMessage.NOTE)))
        assertTrue(continues(inGroup("wxid_b"), inGroup("wxid_b")))
        assertFalse(continues(inGroup("wxid_b"), inGroup("wxid_c")))
    }

    @Test fun aRowIsAsBeforeForTheNextMessage() {
        val frame = Frame()
        val views = Views(avatarMask = frame)
        val row = Row(views)
        scope.show(second, views, row, above = first)
        assertEquals(View.INVISIBLE to -2, frame.state to row.upper)
        scope.show(second, views, row, above = first)
        assertEquals(-2, row.upper)
        scope.show(first, views, row)
        assertEquals(4, row.upper)
        scope.show(second, views, row, above = first)
        scope.close()
        assertEquals(4, row.upper)
    }

    @Test fun aMessageWithTheTimeAboveItStandsForItself() {
        val views = Views(avatarMask = Frame(), timeTV = Time(View.VISIBLE))
        val row = Row(views)
        scope.show(second, views, row, above = first)
        assertEquals(4, row.upper)
    }
}
