package me.dartcv.nuke.capability.impl.message

import me.dartcv.nuke.capability.impl.FakeHooks
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.methodOf
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.MessageReceived
import me.dartcv.nuke.capability.spi.EventSink
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.hook.Outcome
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class MessageReceivedSourceTest {
    @Suppress("UNUSED_PARAMETER")
    class Table {
        fun insert(message: FakeMessage, a: Boolean, b: Boolean) = 0L
    }

    private val hooks = FakeHooks()
    private val insert = methodOf(Table::class.java, "insert")
    private val events = mutableListOf<MessageReceived.Payload>()

    @Before fun install() {
        val sink = object : EventSink<MessageReceived.Payload> {
            override fun emit(event: MessageReceived.Payload) {
                events += event
            }
        }
        MessageReceivedSource(hooks.service, FakeQueries(mapOf(MessageQueries.Insert to insert), "message.received"), sink)
            .apply { now = { NOW } }.bootstrap()
    }

    private fun stored(message: FakeMessage, outcome: Outcome = Outcome.Returned(12L)): List<MessageReceived.Payload> {
        events.clear()
        hooks.end(insert, outcome, message, false, true)
        return events.toList()
    }

    private fun payload(peer: Peer, sender: String, content: Element) = listOf(MessageReceived.Payload(peer, sender, "9007199254740993", 1_700_000_000, content))

    @Test fun aTextOfAFriend() =
        assertEquals(payload(Peer(PeerType.FRIEND, "wxid_a"), "wxid_a", Element.Text("hello")), stored(FakeMessage()))

    @Test fun inAGroupTheContentNamesTheSender() {
        val group = Peer(PeerType.GROUP, "1@chatroom")
        fun inGroup(content: String?, type: Int = 1) = stored(FakeMessage("1@chatroom", content, type))
        assertEquals(payload(group, "wxid_b", Element.Text("hi: you\nthere")), inGroup("wxid_b:\nhi: you\nthere"))
        assertEquals(payload(group, "old-name_1", Element.Text("hi")), inGroup("old-name_1:\r\nhi"))
        assertEquals("a voice message", payload(group, "7@openim", Element.Other(34)), inGroup("7@openim:3240:1\n", type = 34))
        for (content in listOf("<msg a=\"b:c\"/>", "~SEMI_XML~a:b", "nobody", ":\nhi", "", null)) {
            assertEquals("$content", emptyList<Any>(), inGroup(content))
        }
    }

    @Test fun otherKindsByTheirNumber() {
        val friend = Peer(PeerType.FRIEND, "wxid_a")
        assertEquals(payload(friend, "wxid_a", Element.Other(3)), stored(FakeMessage(content = "<msg/>", type = 3)))
        assertEquals("a text without any", payload(friend, "wxid_a", Element.Other(1)), stored(FakeMessage(content = null)))
    }

    @Test fun onlyNewsOfOthers() {
        val silent = mapOf(
            "the user's own" to FakeMessage(isSend = 1),
            "a note" to FakeMessage(type = 10000),
            "made on this phone" to FakeMessage(serverId = 0),
            "of an official account" to FakeMessage(talker = "gh_0123456789ab"),
            "of WeChat" to FakeMessage(talker = "weixin"),
            "of nobody" to FakeMessage(talker = null),
            "older than ten minutes" to FakeMessage(createTime = NOW - 600_001),
        )
        for ((what, message) in silent) assertEquals(what, emptyList<Any>(), stored(message))
        assertEquals("not older yet", 1, stored(FakeMessage(createTime = NOW - 600_000)).size)
    }

    @Test fun whatWeChatCouldNotStoreDidNotArrive() {
        for (outcome in listOf(Outcome.Returned(-1L), Outcome.Returned(0L), Outcome.Thrown(IllegalStateException()))) {
            assertEquals(emptyList<Any>(), stored(FakeMessage(), outcome))
        }
    }

    private companion object {
        const val NOW = 1_700_000_060_000
    }
}
