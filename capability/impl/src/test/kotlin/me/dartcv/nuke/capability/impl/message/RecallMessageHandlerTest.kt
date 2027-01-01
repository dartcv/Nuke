package me.dartcv.nuke.capability.impl.message

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeHooks
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.impl.methodOf
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.RecallMessage
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.hook.Outcome
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class RecallMessageHandlerTest {
    @Suppress("unused", "PropertyName")
    class Message(val field_talker: String, val field_msgSvrId: Long, val field_isSend: Int, val field_type: Int = 1)

    @Suppress("unused")
    class Request(val message: Message, val note: String?, val ticket: String)

    @Suppress("UNUSED_PARAMETER")
    class Queue {
        fun add(request: Request): Boolean = free.also { if (it) queued += request }
        fun onSceneEnd(kind: Int, code: Int, text: String?, request: Request?) = Unit
    }

    object Host {
        private val queue = Queue()
        @JvmStatic fun queue() = queue
        @Suppress("UNUSED_PARAMETER")
        @JvmStatic fun find(talker: String, id: Long) = messages.find { it.field_msgSvrId == id }
    }

    private val hooks = FakeHooks()
    private val end = methodOf(Queue::class.java, "onSceneEnd")
    private val queries = FakeQueries(
        mapOf(
            MessageQueries.ByServerId to methodOf(Host::class.java, "find"),
            MessageQueries.NewRecall to Request::class.java.declaredConstructors.single(),
            MessageQueries.Queue to methodOf(Host::class.java, "queue"),
            MessageQueries.Enqueue to methodOf(Queue::class.java, "add"),
            MessageQueries.RequestEnd to end,
        ),
        "message.recall",
    )
    private val handler = RecallMessageHandler(hooks.service, FakeHost(), queries).apply {
        note = { "recalled" }
        bootstrap()
    }

    @Before fun reset() {
        queued.clear()
        free = true
        messages = listOf(Message("wxid_a", 1, 1), Message("wxid_a", 2, 0), Message("wxid_a", 3, 1, 419430449), Message("wxid_b", 4, 1), Message("wxid_a", 5, 1))
    }

    private fun recall(id: String) =
        RecordingReply<Unit>().also { handler.handle(FakeContext(), RecallMessage.Request(Peer(PeerType.FRIEND, "wxid_a"), id), it) }

    private fun finish(request: Request?, kind: Int = 0, code: Int = 0) = hooks.end(end, Outcome.Returned(null), kind, code, null, request)

    @Test fun answersWhenItsOwnRequestHasEnded() {
        val (first, second) = listOf(recall("1"), recall("5"))
        finish(null)
        assertEquals(0, first.log.size + second.log.size)
        finish(queued[1], kind = 4, code = -430)
        assertEquals(listOf(0, 1), listOf(first.log.size, second.log.size))
        finish(queued[0])
        assertEquals(listOf("ok"), first.log)
        assertEquals("recalled", queued[0].note)
        finish(queued[0])
        assertEquals("only once", 1, first.log.size)
        assertEquals(true, second.log.single().contains("-430"))
    }

    @Test fun asksTheServerOnlyAboutTheUsersOwnMessages() {
        val answers = listOf("2", "3", "4", "6", "x").map { recall(it).log.single() }
        assertEquals(0, queued.size)
        assertEquals(false, "ok" in answers)
    }

    @Test fun saysThatWeChatRefused() {
        free = false
        assertEquals(1, recall("1").log.size)
    }

    private companion object {
        val queued = ArrayList<Request>()
        var free = true
        var messages = emptyList<Message>()
    }
}
