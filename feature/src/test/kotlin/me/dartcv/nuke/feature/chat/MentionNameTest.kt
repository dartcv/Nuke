package me.dartcv.nuke.feature.chat

import android.view.View
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.query.defs.MessageQueries
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class MentionNameTest {
    private object Host {
        @JvmStatic @Suppress("UNUSED_PARAMETER") fun name(button: View, id: String) = Unit
        @JvmStatic @Suppress("UNUSED_PARAMETER") fun insert(message: Any, notify: Boolean) = Unit
    }

    private fun method(name: String) = Host::class.java.declaredMethods.single { it.name == name }

    private val group = Peer(PeerType.GROUP, "1@chatroom")
    private val scope = FakeScope(FakeChat.queries + mapOf(ChatInputQueries.NameButton to method("name"), MessageQueries.Insert to method("insert")))
        .apply { showsDialogs = true }.install(MentionName)

    @After fun stop() = scope.close()

    /** What goes out when WeChat is about to store [text]. */
    private fun sent(text: String, talker: String = group.id, type: Int = StoredMessage.TEXT, own: Int = 1): String =
        TableMessage(field_type = type, field_isSend = own, field_talker = talker, field_content = text)
            .also { scope.call(method("insert"), it, true) }.let { StoredMessage(it).content }

    private fun ask(text: String, name: String, isSent: Boolean = true) {
        with(MentionName) { scope.ask(group, text) { isSent } }
        scope.dialogs.last().answer(1, emptyList(), name)
    }

    @Test fun theNameIsForTheNextMessageOfThatChatOnly() {
        ask("@Anna\u2005@Ben B.\u2005Hi", "Boss")
        assertEquals("@Anna\u2005Hi", sent("@Anna\u2005Hi", talker = "2@chatroom"))
        assertEquals("@Boss\u2005@Boss\u2005Hi", sent("@Anna\u2005@Ben B.\u2005Hi"))
        assertEquals("@Anna\u2005Hi", sent("@Anna\u2005Hi"))
    }

    /** Only what WeChat itself ends with its own space is a mention. */
    @Test fun otherTextStaysAsItIs() {
        scope.values[MentionName.fixed] = "\$1"
        assertEquals("a@b.c @Anna @\$1\u2005Hi", sent("a@b.c @Anna @Ben\u2005Hi"))
    }

    @Test fun theFixedNameIsForEveryMentionOfTheUsersOwn() {
        scope.values[MentionName.fixed] = " @Boss "
        repeat(2) { assertEquals("@Boss\u2005Hi", sent("@Anna\u2005Hi")) }
        assertEquals("@Anna\u2005Hi", sent("@Anna\u2005Hi", own = 0))
        assertEquals("@Anna\u2005Hi", sent("@Anna\u2005Hi", type = StoredMessage.QUOTE))
        assertEquals("@Anna\u2005Hi", sent("@Anna\u2005Hi", talker = "wxid_a"))
        ask("@Anna\u2005Hi", "Once")
        assertEquals("@Once\u2005Hi", sent("@Anna\u2005Hi"))
    }

    @Test fun nothingIsAskedWithoutAMention() {
        with(MentionName) { scope.ask(group, "Hi @Anna") { error("Nothing to send") } }
        assertEquals(0 to 1, scope.dialogs.size to scope.toasts.size)
    }

    @Test fun aNameThatWasNotSentIsForgotten() {
        ask("@Anna\u2005Hi", "Boss", isSent = false)
        assertEquals(1, scope.toasts.size)
        assertEquals("@Anna\u2005Hi", sent("@Anna\u2005Hi"))
    }

    /** There is nothing left of it, and a mention without a name is none. */
    @Test fun anAtAloneIsNoName() {
        ask("@Anna\u2005Hi", " @ ")
        assertEquals(1, scope.toasts.size)
        assertEquals("@Anna\u2005Hi", sent("@Anna\u2005Hi"))
    }
}
