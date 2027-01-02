package me.dartcv.nuke.capability.impl.payment

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.impl.methodOf
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.payment.OpenGift
import me.dartcv.nuke.capability.spec.payment.OpenGift.State
import me.dartcv.nuke.protocol.codec.ProtoMessage
import me.dartcv.nuke.protocol.codec.ProtoWriter
import me.dartcv.nuke.protocol.transport.CgiClient
import me.dartcv.nuke.protocol.transport.CgiRequest
import me.dartcv.nuke.protocol.transport.CgiResult
import me.dartcv.nuke.query.defs.MessageQueries
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class OpenGiftHandlerTest {
    @Suppress("unused", "PropertyName")
    class Message(
        val field_msgSvrId: Long, val field_talker: String, more: String = "", kind: Int = 1, val field_type: Int = -2130706383, val field_isSend: Int = 0,
        order: String = "3725",
    ) {
        val field_content = (if (field_isSend == 0 && "@chatroom" in field_talker) "wxid_x:\n" else "") +
            "<msg><appmsg><ecsgift><subtype>$kind</subtype>$more<appmsg_sign>s1</appmsg_sign>" +
            "<gifts><gift><orderid>$order</orderid></gift><gift><orderid>1</orderid></gift></gifts></ecsgift></appmsg></msg>"
    }

    object Host {
        @JvmStatic fun find(talker: String, id: Long) = messages.find { it.field_msgSvrId == id && it.field_talker == talker }
    }

    private val sent = mutableListOf<CgiRequest>()
    private var answer: CgiResult = CgiResult.Ok(0, 0, null, byteArrayOf())
    private val handler = OpenGiftHandler(FakeHost(), FakeQueries(mapOf(MessageQueries.ByServerId to methodOf(Host::class.java, "find")), "payment.open_gift"))
        .also { it.client = CgiClient { request, callback -> sent += request; callback(answer) } }

    @Before fun clear() = messages.clear()

    private fun open(message: Message) = RecordingReply<OpenGift.Response>().also {
        messages += message
        val type = if ("@chatroom" in message.field_talker) PeerType.GROUP else PeerType.FRIEND
        handler.handle(FakeContext(), OpenGift.Request(Peer(type, message.field_talker), message.field_msgSvrId.toString()), it)
    }

    private fun answers(status: Long?, words: String = "", isTaken: Boolean = false) {
        val body = ProtoWriter().bytes(1, ProtoWriter().varint(1, 0).toByteArray())
        if (isTaken) body.varint(2, 1)
        if (status != null) body.bytes(4, ProtoWriter().string(1, words).varint(2, 1).varint(3, 7).varint(4, status).toByteArray())
        answer = CgiResult.Ok(0, 0, null, body.toByteArray())
    }

    @Test fun asksWhatWeChatsPageAsks() {
        answers(3, "to be accepted")
        assertEquals(OpenGift.Response(State.TAKEN, "to be accepted"), open(Message(1, GROUP)).value)
        open(Message(2, "wxid_a", field_type = -2113929167, order = "18446744073709551615"))
        assertEquals(listOf("/cgi-bin/mmbiz-bin/mmec_takepresent" to 24172), sent.map { it.uri to it.cgi }.distinct())
        val (group, friend) = sent.map { ProtoMessage.parse(it.body) }
        assertEquals(listOf(3725L, 1L, 1L), listOf(2, 3, 5).map(group::long))
        assertEquals("s1", group.bytes(4)!!.decodeToString())
        assertEquals("from a friend", 0L, friend.long(3))
        assertEquals("the number has 64 bits without a sign", -1L, friend.long(2))
    }

    @Test fun tellsWhatBecameOfIt() {
        fun state(status: Long?, isTaken: Boolean = false, more: String = "") = answers(status, isTaken = isTaken).let { open(Message(1, GROUP, more)).value?.state }
        assertEquals(listOf(State.TAKEN_BEFORE, State.GONE, State.TAKEN, State.GONE), listOf(1L, 2L, 3L, 4L).map { state(it) })
        assertEquals("without a status", State.TAKEN, state(null, isTaken = true))
        messages.clear()
        val draw = "<takemethod>1</takemethod>"
        assertEquals(listOf(State.JOINED, State.JOINED, State.TAKEN, State.GONE), listOf(state(8, more = draw), state(0, true, draw), state(3, true, draw), state(2, more = draw)))
    }

    @Test fun doesNotCallItDoneWhenWeChatSaysNothing() {
        answers(0)
        assertEquals(listOf("rejected 0 WeChat did not say that the gift is the user's"), open(Message(1, GROUP)).log)
        answers(5, "ask later")
        assertEquals(listOf("rejected 0 ask later"), open(Message(2, GROUP)).log)
        answer = CgiResult.Ok(4, -30, "too often", byteArrayOf())
        assertEquals(listOf("rejected -30 too often"), open(Message(3, GROUP)).log)
    }

    @Test fun asksForNothingThatIsNotTheUsers() {
        val others = "<takemethod>2</takemethod><recvusername>wxid_b</recvusername>"
        assertEquals(listOf(State.NOT_FOR_USER, State.NOT_FOR_USER), listOf(Message(1, GROUP, others), Message(2, GROUP, field_isSend = 1)).map { open(it).value!!.state })
        val invalid = listOf(
            Message(3, GROUP, kind = 4), Message(4, GROUP, "<disable_receive>1</disable_receive>"), Message(5, GROUP, field_type = 436207665),
            Message(6, GROUP, "<gifts><gift><orderid></orderid></gift></gifts>"),
        )
        assertEquals(List(4) { listOf("INVALID_ARGUMENT false") }, invalid.map { open(it).log })
        assertEquals(0, sent.size)
        answers(3)
        assertEquals("for the user alone", State.TAKEN, open(Message(7, GROUP, "<takemethod>2</takemethod><recvusername>wxid_me</recvusername>")).value!!.state)
    }

    private companion object {
        const val GROUP = "1@chatroom"
        val messages = mutableListOf<Message>()
    }
}
