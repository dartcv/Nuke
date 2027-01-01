package me.dartcv.nuke.capability.impl.payment

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeHooks
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.impl.methodOf
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.payment.AcceptTransfer
import me.dartcv.nuke.capability.spec.payment.AcceptTransfer.State
import me.dartcv.nuke.host.service.Account
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.query.defs.PaymentQueries
import me.dartcv.nuke.runtime.hook.Outcome
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class AcceptTransferHandlerTest {
    @Suppress("unused", "PropertyName")
    class Message(val field_msgSvrId: Long, val field_talker: String, more: String = "", kind: String = "1", val field_isSend: Int = 0) {
        val field_type = 419430449
        val field_content = (if (field_isSend == 0 && "@chatroom" in field_talker) "wxid_x:\n" else "") +
            "<msg><appmsg><wcpayinfo><paysubtype>$kind</paysubtype><transcationid>T1</transcationid><transferid>T2</transferid>" +
            "<invalidtime>99</invalidtime>$more</wcpayinfo></appmsg></msg>"
    }

    abstract class Scene(vararg val arguments: Any?)

    class Question(a: Int, b: String, c: String, d: Int, e: String?, f: String) : Scene(a, b, c, d, e, f) {
        @Suppress("UNUSED_PARAMETER", "unused")
        fun onGYNetEnd(code: Int, text: String?, answer: JSONObject) = Unit
    }

    class Confirmation(a: String, b: String, c: Int, d: String, e: String, f: Int, g: String?, h: Int, i: String, j: Map<*, *>?, k: Long, l: String, m: String) :
        Scene(a, b, c, d, e, f, g, h, i, j, k, l, m) {
        @Suppress("UNUSED_PARAMETER", "unused")
        fun onGYNetEnd(code: Int, text: String?, answer: JSONObject) = Unit
    }

    @Suppress("UNUSED_PARAMETER")
    class Queue {
        fun add(request: Scene): Boolean = true.also { queued += request }
        fun onSceneEnd(kind: Int, code: Int, text: String?, request: Scene?) = Unit
    }

    object Host {
        private val queue = Queue()
        @JvmStatic fun queue() = queue
        @JvmStatic fun find(talker: String, id: Long) = messages.find { it.field_msgSvrId == id && it.field_talker == talker }
    }

    private val hooks = FakeHooks()
    private val end = methodOf(Queue::class.java, "onSceneEnd")
    private val asked = methodOf(Question::class.java, "onGYNetEnd")
    private val answered = methodOf(Confirmation::class.java, "onGYNetEnd")
    private val host = FakeHost()
    private val handler = AcceptTransferHandler(
        hooks.service, host,
        FakeQueries(
            mapOf(
                MessageQueries.ByServerId to methodOf(Host::class.java, "find"),
                MessageQueries.Queue to methodOf(Host::class.java, "queue"),
                MessageQueries.Enqueue to methodOf(Queue::class.java, "add"),
                MessageQueries.RequestEnd to end,
                PaymentQueries.TransferAsked to asked,
                PaymentQueries.TransferAnswered to answered,
            ),
            "payment.accept_transfer",
        ),
    ).apply { bootstrap() }

    @Before fun reset() {
        queued.clear()
        messages = listOf(
            Message(1, "wxid_a"), Message(2, "wxid_a", kind = "3"), Message(3, "wxid_a", field_isSend = 1),
            Message(4, GROUP, "<receiver_username>other</receiver_username>"), Message(5, GROUP, "<receiver_username>wxid_me</receiver_username>"),
        )
    }

    private fun accept(id: String, chat: String = "wxid_a") = RecordingReply<AcceptTransfer.Response>().also {
        handler.handle(FakeContext(), AcceptTransfer.Request(Peer(if (chat == GROUP) PeerType.GROUP else PeerType.FRIEND, chat), id), it)
    }

    private fun finish(json: String?, kind: Int = 0, code: Int = 0) {
        val request = queued.last()
        if (json != null) hooks.endOn(request, if (request is Question) asked else answered, Outcome.Returned(null), code, "", JSONObject(json))
        hooks.end(end, Outcome.Returned(null), kind, code, null, request)
    }

    @Test fun asksAcceptsAndMakesSure() {
        val reply = accept("1")
        assertEquals(listOf(0, "T1", "T2", 99, null, ""), queued.single().arguments.toList())
        finish("""{"trans_status":2000,"fee":500,"recv_account_info":{"recv_channel":[{"recv_channel_type":7},{"recv_channel_type":3,"bind_serial":"b","recv_channel_avail_state":1}]}}""")
        assertEquals(listOf("T1", "T2", 0, "confirm", "wxid_a", 99, null, 3, "b", null, 0L, "wxid_a", ""), queued.last().arguments.toList())
        finish("{}")
        assertEquals(0, reply.log.size)
        finish("""{"trans_status":2001}""")
        assertEquals(AcceptTransfer.Response(State.ACCEPTED, 500), reply.value)
        assertEquals(3, queued.size)
    }

    @Test fun neverConfirmsWhatIsNotForTheUserOrNotWaiting() {
        val groups = listOf("""{"trans_status":2000,"trade_mem_type":2}""", """{"trans_status":2000,"trade_mem_type":1,"is_payer":true}""")
        val states = groups.map { json -> accept("5", GROUP).also { finish(json) }.value?.state } +
            listOf(2001, 2003).map { status -> accept("1").also { finish("""{"trans_status":$status}""") }.value?.state }
        assertEquals(listOf(State.NOT_FOR_USER, State.NOT_FOR_USER, State.ACCEPTED_BEFORE, State.GONE), states)
        assertEquals(listOf(State.NOT_FOR_USER, State.NOT_FOR_USER), listOf(accept("3"), accept("4", GROUP)).map { it.value?.state })
        assertEquals(null, accept("2").value)
        host.account = Account("other", null, emptyList())
        accept("1")
        host.account = Account("wxid_me", null, emptyList())
        finish("""{"trans_status":2000}""")
        assertEquals("only questions", emptyList<Scene>(), queued.filterIsInstance<Confirmation>())
    }

    @Test fun saysWhenItIsNotKnownWhatHappened() {
        val waiting = """{"trans_status":2000}"""
        val unreached = accept("1").also { finish(null, kind = 1, code = -1) }
        val refused = accept("1").also { finish("{}", kind = 1000, code = 416) }
        val uncertain = accept("1").also { finish(waiting) }.also { finish(null, kind = 1, code = -1) }
        val unsure = accept("1").also { finish(waiting) }.also { finish("{}") }.also { finish(null, kind = 1, code = -1) }
        val asksTheUser = accept("1").also { finish(waiting) }.also { finish("{}") }.also { finish(waiting) }
        assertEquals(listOf("NOT_READY", "rejected", "TIMEOUT", "TIMEOUT", "rejected"), listOf(unreached, refused, uncertain, unsure, asksTheUser).map { it.log.single().substringBefore(' ') })
    }

    private companion object {
        const val GROUP = "1@chatroom"
        val queued = ArrayList<Scene>()
        var messages = emptyList<Message>()
    }
}
