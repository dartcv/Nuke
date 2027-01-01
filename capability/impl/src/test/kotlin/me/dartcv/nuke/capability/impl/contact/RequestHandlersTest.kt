package me.dartcv.nuke.capability.impl.contact

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeDatabase
import me.dartcv.nuke.capability.impl.FakeHooks
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.impl.conversation.WeChat
import me.dartcv.nuke.capability.impl.methodOf
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.contact.AcceptRequest
import me.dartcv.nuke.capability.spec.contact.SetRemark
import me.dartcv.nuke.query.defs.ContactQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.hook.Outcome
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class RequestHandlersTest {
    data class Acceptance(val kind: Int, val who: String, val ticket: String, val scene: Int, val group: String?, val sees: Int, val labels: List<String>?, val more: Any?)

    class Queue {
        @Suppress("unused") fun add(request: Any): Boolean {
            sent += request
            hooks.end(ADD, Outcome.Returned(true), request)
            return true
        }

        @Suppress("unused", "UNUSED_PARAMETER") fun onSceneEnd(kind: Int, code: Int, text: String?, request: Any) = Unit
    }

    private val host = FakeHost()
    private val accept: AcceptRequestHandler

    init {
        hooks = FakeHooks()
        sent.clear()
        accept = AcceptRequestHandler(
            hooks.service, host,
            FakeQueries(
                FakeDatabase.queries + mapOf(
                    ContactQueries.NewAcceptance to Acceptance::class.java.declaredConstructors.single(), MessageQueries.Queue to methodOf(RequestHandlersTest::class.java, "queue"),
                    MessageQueries.Enqueue to ADD, MessageQueries.RequestEnd to END,
                ),
                "contact.accept_request",
            ),
        ).apply { bootstrap() }
    }

    @Before fun reset() {
        FakeDatabase.reset()
        WeChat.done.clear()
        FakeDatabase.tables["rcontact"] = listOf(listOf("wxid_old", null, "Old", null))
        FakeDatabase.tables["fmessage_msginfo"] = listOf(listOf("<msg fromusername=\"wxid_new\" ticket=\"v4_a@stranger\" scene=\"14\" chatroomusername=\"1@chatroom\"/>"))
    }

    private fun friend(id: String) = Peer(PeerType.FRIEND, id)
    private fun accept(id: String) = RecordingReply<Unit>().also { accept.handle(FakeContext(), AcceptRequest.Request(friend(id)), it) }

    @Test fun acceptsWithTheTicketOfTheRequest() {
        val reply = accept("wxid_new")
        assertEquals(Acceptance(3, "wxid_new", "v4_a@stranger", 14, "1@chatroom", 0, null, null), sent.single())
        assertEquals(emptyList<String>(), reply.log)
        hooks.end(END, Outcome.Returned(null), 0, 0, "", sent.single())
        assertEquals(listOf("ok"), reply.log)
    }

    @Test fun tellsWhatTheServerRefused() {
        val reply = accept("wxid_new")
        hooks.end(END, Outcome.Returned(null), 4, -24, "too often", sent.single())
        assertEquals(listOf("rejected -24 too often"), reply.log)
    }

    @Test fun acceptsNobodyWhoHasNotAsked() {
        assertEquals("a friend already", listOf("ok"), accept("wxid_old").log)
        FakeDatabase.tables["fmessage_msginfo"] = emptyList()
        assertEquals(listOf("NOT_FOUND false"), accept("wxid_new").log)
        assertEquals(listOf("INVALID_ARGUMENT false"), accept("weixin").log)
        host.account = null
        assertEquals(listOf("NOT_READY true"), accept("wxid_new").log)
        assertEquals(emptyList<Any>(), sent)
    }

    @Test fun onlyFriendsGetAName() {
        val handler = SetRemarkHandler(host, FakeQueries(FakeDatabase.queries + WeChat.queries, "contact.set_remark"))
        fun name(id: String) = RecordingReply<Unit>().also { handler.handle(FakeContext(), SetRemark.Request(friend(id), "Mum"), it) }.log
        assertEquals(listOf("ok"), name("wxid_old"))
        assertEquals(listOf("NOT_FOUND false"), name("wxid_new"))
        assertEquals(listOf("remark wxid_old Mum"), WeChat.done)
    }

    companion object {
        private lateinit var hooks: FakeHooks
        private val sent = ArrayList<Any>()
        private val queue = Queue()
        private val ADD = methodOf(Queue::class.java, "add")
        private val END = methodOf(Queue::class.java, "onSceneEnd")

        @JvmStatic fun queue() = queue
    }
}
