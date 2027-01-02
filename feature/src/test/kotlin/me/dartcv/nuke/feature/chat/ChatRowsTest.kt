package me.dartcv.nuke.feature.chat

import android.view.View
import android.widget.TextView
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.chat.FakeChat.Adapter
import me.dartcv.nuke.feature.chat.FakeChat.Context
import me.dartcv.nuke.feature.chat.FakeChat.Group
import me.dartcv.nuke.feature.chat.FakeChat.GroupedItem
import me.dartcv.nuke.feature.chat.FakeChat.Holder
import me.dartcv.nuke.feature.chat.FakeChat.ListView
import me.dartcv.nuke.feature.chat.FakeChat.Params
import me.dartcv.nuke.feature.chat.FakeChat.Views
import me.dartcv.nuke.feature.chat.FakeChat.show
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.query.defs.ChatScreenQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.lang.reflect.Method

class ChatRowsTest {
    private val scope = FakeScope(FakeChat.queries)

    @Test fun tellsTheMessageOfARowAndItsViews() {
        val rows = ArrayList<ChatRow>()
        scope.watchRows { rows += it }
        val avatar = View(null)
        val name = TextView(null)
        val text = View(null)
        scope.show(TableMessage(field_talker = "1@chatroom", field_isSend = 1), Views(avatar, userTV = name, main = text))

        val row = rows.single()
        assertEquals("1@chatroom", row.message.talker)
        assertEquals(true, row.message.isOwn)
        assertSame(avatar, row.avatar)
        assertSame(name, row.name)
        assertSame(text, row.content)
        assertNull(row.time)
    }

    @Test fun whoAddsToARowComesAfterWhoWritesIntoIt() {
        val order = ArrayList<String>()
        // However they were turned on.
        for (turn in listOf(listOf(3, 2, 1), listOf(1, 2, 3), listOf(2, 3, 1))) {
            order.clear()
            val scope = FakeScope(FakeChat.queries)
            for (i in turn) when (i) {
                1 -> scope.watchRows(LAYOUT_PRIORITY) { order += "decides" }
                2 -> scope.watchRows { order += "writes" }
                else -> scope.watchRows(ADDITION_PRIORITY) { order += "adds" }
            }
            scope.show(TableMessage(), Views())
            assertEquals(listOf("decides", "writes", "adds"), order)
        }
    }

    @Test fun findsTheMessageInWhatExtendsAnItem() {
        val bind = FakeChat.queries.getValue(ChatScreenQueries.BindRow) as Method
        var talker = ""
        scope.watchRows { talker = it.message.talker }
        scope.call(bind, Holder(Group()), GroupedItem(Params(Context("x"), TableMessage(field_talker = "x"))), 3)
        assertEquals("x", talker)
    }

    @Test fun findsTheChatThatIsShown() {
        val closed = ListView(Adapter(Context("closed")), shown = false)
        val open = ListView(Adapter(Context("open")))
        assertEquals("open", scope.openChatIn(Group(closed, Group(View(null), open)))?.peer)
        assertNull(scope.openChatIn(Group(closed)))
        assertNull(scope.openChatIn(ListView(null)))
    }
}
