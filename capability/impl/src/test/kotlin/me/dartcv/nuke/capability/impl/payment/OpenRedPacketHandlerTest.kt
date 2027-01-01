package me.dartcv.nuke.capability.impl.payment

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeHooks
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.impl.methodOf
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.payment.OpenRedPacket
import me.dartcv.nuke.capability.spec.payment.OpenRedPacket.State
import me.dartcv.nuke.host.service.Account
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.query.defs.PaymentQueries
import me.dartcv.nuke.runtime.hook.Outcome
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class OpenRedPacketHandlerTest {
    @Suppress("unused", "PropertyName")
    class Message(val field_msgSvrId: Long, val field_content: String, val field_type: Int = 436207665, val field_talker: String = "1@chatroom", val field_isSend: Int = 0)

    abstract class Scene(vararg val arguments: Any?) {
        abstract fun onGYNetEnd(code: Int, text: String?, answer: JSONObject)
    }

    open class Ask(a: Int, b: Int, c: String, d: String, e: Int, f: String, g: String?) : Scene(a, b, c, d, e, f, g) {
        override fun onGYNetEnd(code: Int, text: String?, answer: JSONObject) = Unit
    }
    class UnionAsk(a: Int, b: Int, c: String, d: String, e: Int, f: String) : Ask(a, b, c, d, e, f, null)
    open class Open(a: Int, b: Int, c: String, d: String, e: String?, f: String, g: String, h: String, i: String, j: String) : Scene(a, b, c, d, e, f, g, h, i, j) {
        @Suppress("unused")
        constructor(a: Int, b: Int, c: String, d: String, e: String?, f: String, g: String, h: String, i: String) : this(a, b, c, d, e, f, g, h, i, "")
        override fun onGYNetEnd(code: Int, text: String?, answer: JSONObject) = Unit
    }
    class UnionOpen(a: Int, b: Int, c: String, d: String, e: String?, f: String, g: String, h: String, i: String, j: String) : Open(a, b, c, d, e, f, g, h, i, j)

    @Suppress("UNUSED_PARAMETER")
    class Queue {
        fun add(request: Scene): Boolean = true.also { queued += request }
        fun onSceneEnd(kind: Int, code: Int, text: String?, request: Scene?) = Unit
    }

    object Host {
        private val queue = Queue()
        @JvmStatic fun queue() = queue
        @Suppress("UNUSED_PARAMETER")
        @JvmStatic fun find(talker: String, id: Long) = messages.find { it.field_msgSvrId == id }
    }

    private val hooks = FakeHooks()
    private val end = methodOf(Queue::class.java, "onSceneEnd")
    private val asked = methodOf(Ask::class.java, "onGYNetEnd")
    private val opened = methodOf(Open::class.java, "onGYNetEnd")
    private val host = FakeHost(Account("me", "Me", listOf("small", "big")))
    private val context = FakeContext()
    private val handler = OpenRedPacketHandler(
        hooks.service, host,
        FakeQueries(
            mapOf(
                MessageQueries.ByServerId to methodOf(Host::class.java, "find"),
                MessageQueries.Queue to methodOf(Host::class.java, "queue"),
                MessageQueries.Enqueue to methodOf(Queue::class.java, "add"),
                MessageQueries.RequestEnd to end,
                PaymentQueries.RedPacketAsked to asked,
                PaymentQueries.RedPacketOpened to opened,
                PaymentQueries.NewUnionAsk to UnionAsk::class.java.declaredConstructors.single(),
                PaymentQueries.NewUnionOpen to UnionOpen::class.java.declaredConstructors.single(),
            ),
            "payment.open_red_packet",
        ),
    ).apply { bootstrap() }

    @Before fun reset() {
        queued.clear()
        messages = listOf(
            Message(1, packet("sendid=77&channelid=2&msgtype=1")),
            Message(2, packet("sendid=78", "<sceneid>1005</sceneid>")),
            Message(3, packet("sendid=79", "<exclusive_recv_username>other</exclusive_recv_username>")),
            Message(4, packet("sendid=80"), field_type = 419430449),
            Message(5, "wxid_a:\n<msg><appmsg><wcpayinfo><nativeurl>weixin://openNativeUrl/other?sendid=1</nativeurl></wcpayinfo></appmsg></msg>"),
        )
    }

    private fun packet(query: String, more: String = "") =
        "wxid_a:\n<msg><appmsg><wcpayinfo><nativeurl><![CDATA[$URL?$query]]></nativeurl>$more</wcpayinfo></appmsg></msg>"

    private fun open(id: String) =
        RecordingReply<OpenRedPacket.Response>().also { handler.handle(context, OpenRedPacket.Request(Peer(PeerType.GROUP, "1@chatroom"), id), it) }

    private fun finish(json: String?, kind: Int = 0, code: Int = 0, text: String? = null) {
        val request = queued.last()
        if (json != null) hooks.endOn(request, if (request is Ask) asked else opened, Outcome.Returned(null), 0, "", JSONObject(json))
        hooks.end(end, Outcome.Returned(null), kind, code, text, request)
    }

    @Test fun asksAndThenOpens() {
        val reply = open("1")
        assertEquals(listOf(1, 2, "77", "$URL?sendid=77&channelid=2&msgtype=1", 0, "v1.0", "1@chatroom"), queued.single().arguments.toList())
        finish("""{"hbStatus":2,"receiveStatus":0,"timingIdentifier":"ticket"}""")
        assertEquals(0, reply.log.size)
        assertEquals(listOf(1, 2, "77", "$URL?sendid=77&channelid=2&msgtype=1", "small", "Me", "1@chatroom", "v1.0", "ticket", ""), queued.last().arguments.toList())
        finish("""{"receiveStatus":2,"amount":123}""")
        assertEquals(OpenRedPacket.Response(State.TAKEN, 123), reply.value)
        assertEquals(2, queued.size)
    }

    @Test fun thoseOfWeComHaveTheirOwnRequests() {
        open("2")
        finish("""{"timingIdentifier":"ticket"}""")
        assertEquals(listOf(UnionAsk::class, UnionOpen::class), queued.map { it::class })
    }

    @Test fun opensNothingWhereNothingIsLeft() {
        val states = listOf("""{"receiveStatus":2}""", """{"receiveStatus":1}""", """{"hbStatus":4}""", """{"hbStatus":5}""").map { json ->
            open("1").also { finish(json) }.value?.state
        }
        assertEquals(listOf(State.TAKEN_BEFORE, State.NOT_FOR_USER, State.EMPTY, State.EXPIRED), states)
        assertEquals(State.NOT_FOR_USER, open("3").value?.state)
        assertEquals("only asked", 4, queued.size)
    }

    @Test fun otherMessagesAreRefusedWithoutARequest() {
        assertEquals(listOf(0, 0, 0, 0), listOf("4", "5", "6", "x").map { id -> open(id).also { assertEquals(1, it.log.size) }.value?.let { 1 } ?: 0 })
        assertEquals(0, queued.size)
    }

    @Test fun onlyWhatWasNotOpenedMayBeTriedAgain() {
        val unreached = open("1").also { finish(null, kind = 1, code = -1) }
        assertEquals(true, "NOT_READY" in unreached.log.single())
        val refused = open("1").also { finish(null, kind = 1000, code = -1000, text = "no") }
        assertEquals(true, "rejected -1000 no" in refused.log.single())
        val uncertain = open("1").also { finish("""{"timingIdentifier":"ticket"}""") }.also { finish(null, kind = 1, code = -1) }
        assertEquals(true, "TIMEOUT" in uncertain.log.single())
    }

    @Test fun doesNotOpenForSomebodyElseOrTooLate() {
        open("1")
        host.account = Account("other", null, emptyList())
        finish("""{"timingIdentifier":"ticket"}""")
        host.account = Account("me", null, emptyList())
        open("1")
        context.isCanceled = true
        finish("""{"timingIdentifier":"ticket"}""")
        assertEquals("two questions", 2, queued.size)
    }

    private companion object {
        const val URL = "wxpay://c2cbizmessagehandler/hongbao/receivehongbao"
        val queued = ArrayList<Scene>()
        var messages = emptyList<Message>()
    }
}
