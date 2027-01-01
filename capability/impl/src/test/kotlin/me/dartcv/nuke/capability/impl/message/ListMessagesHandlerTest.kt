package me.dartcv.nuke.capability.impl.message

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeDatabase
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.ListMessages
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class ListMessagesHandlerTest {
    private val handler = ListMessagesHandler(FakeHost(), FakeQueries(FakeDatabase.queries, "message.list"))
    private val club = Peer(PeerType.GROUP, "1@chatroom")

    @Before fun reset() = FakeDatabase.reset()

    private fun list(request: ListMessages.Request) = RecordingReply<ListMessages.Response>().also { handler.handle(FakeContext(), request, it) }

    @Test fun tellsWhoWroteWhat() {
        FakeDatabase.tables["message"] = listOf(
            listOf(5L, 1, 0, 9_000L, "wxid_a:\nhello: you"), listOf(6L, 1, 1, 8_000L, "a:b"), listOf(7L, 3, 0, 7_000L, "wxid_a:\n<msg/>"),
            listOf(0L, 10000, 0, 6_000L, "Somebody joined"),
        )
        assertEquals(
            listOf(
                ListMessages.Message("5", 9, false, "wxid_a", Element.Text("hello: you")), ListMessages.Message("6", 8, true, "wxid_me", Element.Text("a:b")),
                ListMessages.Message("7", 7, false, "wxid_a", Element.Other(3)), ListMessages.Message(null, 6, false, null, Element.Text("Somebody joined")),
            ),
            list(ListMessages.Request(club)).value?.messages,
        )
        assertEquals(listOf("1@chatroom"), FakeDatabase.asked.single().second)
        FakeDatabase.tables["message"] = listOf(listOf(5L, 1, 0, 9_000L, "a: b"))
        val friend = Peer(PeerType.FRIEND, "wxid_a")
        assertEquals("only groups name the sender", ListMessages.Message("5", 9, false, "wxid_a", Element.Text("a: b")), list(ListMessages.Request(friend)).value?.messages?.single())
    }

    @Test fun readsInPages() {
        FakeDatabase.tables["message"] = emptyList()
        list(ListMessages.Request(club, offset = 40, limit = 20))
        list(ListMessages.Request(club, oldestFirst = true))
        val (newest, oldest) = FakeDatabase.asked.map { it.first }
        assertEquals(true, newest.endsWith("order by createTime desc, msgId desc limit 20 offset 40"))
        assertEquals(true, oldest.endsWith("order by createTime, msgId limit 50 offset 0"))
        assertEquals(1, list(ListMessages.Request(Peer(PeerType.FRIEND, "1@chatroom"))).log.size)
    }
}
