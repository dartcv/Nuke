package me.dartcv.nuke.feature.chat

import android.view.View
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.group.ListGroupMembers.Member
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.query.defs.MentionQueries
import me.dartcv.nuke.query.defs.MessageQueries
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class MentionAllTest {
    /** Stand-ins for what WeChat does with a message before it goes out. */
    private object Host {
        val sources = ArrayList<Pair<Any, String>>()
        @JvmStatic @Suppress("UNUSED_PARAMETER") fun name(button: View, id: String) = Unit
        @JvmStatic @Suppress("UNUSED_PARAMETER") fun insert(message: Any, notify: Boolean) = Unit
        @JvmStatic @Suppress("UNUSED_PARAMETER") fun merge(message: Any, node: String, notify: Boolean) = Unit.also { sources += message to node }
    }

    private fun method(name: String) = Host::class.java.declaredMethods.single { it.name == name }

    private val group = Peer(PeerType.GROUP, "1@chatroom")
    private val members = listOf(Member("wxid_a", "Anna", false, name = "A."), Member("wxid_b", " ", false, name = "Ben"), Member("wxid_c", null, false))
    private val scope = FakeScope(
        FakeChat.queries + mapOf(
            ChatInputQueries.NameButton to method("name"), MessageQueries.Insert to method("insert"), MentionQueries.MergeMsgSourceNode to method("merge"),
        ),
    ).apply { showsDialogs = true }.install(MentionAll)

    @After fun stop() = scope.close().also { Host.sources.clear() }

    private fun choose(vararg chosen: Int, from: List<Member> = members) {
        with(MentionAll) { scope.choose(group, "Hi", from) {} }
        scope.dialogs.last().answer(1, chosen.toList())
    }

    private fun insert(talker: String = group.id) = TableMessage(field_type = StoredMessage.TEXT, field_isSend = 1, field_talker = talker)
        .also { scope.call(method("insert"), it, true) }

    private val sent get() = ((scope.calls.last().request as SendMessage.Request).content as Element.Text).text

    /** As WeChat writes it itself: the server tells nobody of a mention that the text does not show. */
    @Test fun theTextShowsEachMentionWithTheNameInTheGroup() {
        choose(0, 1, 2)
        assertEquals("@Anna\u2005@Ben\u2005@wxid_c\u2005Hi", sent)
    }

    /** One that is left out of the list is not in the text either, so there are as many names as ids. */
    @Test fun theTextAndTheSourceNameTheSame() {
        choose(0, 1, from = listOf(Member("weixin", "Team", false), members[0]))
        insert()
        assertEquals("@Anna\u2005Hi" to "<atuserlist><![CDATA[wxid_a]]></atuserlist>", sent to Host.sources.single().second)
    }

    @Test fun theChosenGoIntoTheSourceOfThatMessageOnly() {
        choose(0, 2)
        val message = insert()
        insert()
        assertEquals(listOf(message to "<atuserlist><![CDATA[wxid_a,wxid_c]]></atuserlist>"), Host.sources)
    }

    /** WeChat offers notify@all only to those who manage the group; from anybody else it reaches nobody. */
    @Test fun everybodyIsMentionedById() {
        choose(0, 1, 2)
        insert()
        assertEquals(listOf("<atuserlist><![CDATA[wxid_a,wxid_b,wxid_c]]></atuserlist>"), Host.sources.map { it.second })
    }

    @Test fun anotherChatGetsNoMention() {
        choose(0)
        insert("2@chatroom")
        insert()
        assertEquals(emptyList<Any>(), Host.sources)
    }
}
