package me.dartcv.nuke.capability.impl.message

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeDatabase
import me.dartcv.nuke.capability.impl.FakeHooks
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.impl.methodOf
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.host.service.Account
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.hook.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import kotlin.concurrent.thread

class SendMessageHandlerTest {
    /** In the place of WeChat's request. Making one stores the message. */
    class Request(to: String, text: String, type: Int, flags: Int, extra: Any?, source: String?) {
        @JvmField val id: Long = nextId.also { made += listOf(to, text, type, flags, extra, source) }
    }

    @Suppress("UNUSED_PARAMETER")
    class Queue {
        fun add(request: Request): Boolean = busy().also { queued += request.id }
        fun onSceneEnd(kind: Int, code: Int, text: String?, request: Request?) = Unit
    }

    @Suppress("UNUSED_PARAMETER")
    class Table {
        fun update(id: Long, message: FakeMessage, tell: Boolean) = 0
    }

    object Host {
        private val queue = Queue()
        @JvmStatic fun queue() = queue
    }

    /** WeChat's pair of an error code and an id. */
    class Result(@JvmField val first: Int, @JvmField val second: Long)

    object Apps {
        var sent: List<String?> = emptyList()
        var code = 0
        @JvmStatic fun parse(xml: String): StringBuilder? = StringBuilder(xml)
        @JvmStatic fun send(app: StringBuilder, id: String, name: String, to: String, path: String?, picture: ByteArray?): Result {
            sent = listOf(app.toString(), to)
            return Result(code, 9)
        }
    }

    private val hooks = FakeHooks()
    private val update = methodOf(Table::class.java, "update")
    private val requestEnd = methodOf(Queue::class.java, "onSceneEnd")
    private val queries = FakeQueries(
        FakeDatabase.queries + mapOf(
            MessageQueries.NewText to Request::class.java.declaredConstructors.single(),
            MessageQueries.NewTextId to Request::class.java.getField("id"),
            MessageQueries.Queue to methodOf(Host::class.java, "queue"),
            MessageQueries.Enqueue to methodOf(Queue::class.java, "add"),
            MessageQueries.Update to update,
            MessageQueries.RequestEnd to requestEnd,
            MessageQueries.ParseApp to methodOf(Apps::class.java, "parse"),
            MessageQueries.SendApp to methodOf(Apps::class.java, "send"),
        ),
        "message.send",
    )
    private val host = FakeHost()
    private val handler = handler(host)
    private val friend = Peer(PeerType.FRIEND, "wxid_a")

    private fun handler(host: HostServices) = SendMessageHandler(hooks.service, host, queries).apply { bootstrap() }

    @Before fun reset() {
        FakeDatabase.reset()
        FakeDatabase.tables["rcontact"] = listOf(listOf("wxid_a", null, "A", null))
        FakeDatabase.tables["chatroom"] = listOf(listOf("1@chatroom", null, "Club", null, null))
        made.clear()
        queued.clear()
        nextId = 7
        busy = { true }
    }

    private fun send(
        peer: Peer = friend, content: Element = Element.Text("hello"), context: FakeContext = FakeContext(), handler: SendMessageHandler = this.handler,
        note: String? = null,
    ) = RecordingReply<SendMessage.Response>().also { handler.handle(context, SendMessage.Request(peer, content, note), it) }

    private fun updated(id: Long, status: Int, serverId: Long = 0) = hooks.end(update, Outcome.Returned(1), id, FakeMessage(status = status, serverId = serverId, isSend = 1), true)
    private fun ended(code: Int) = hooks.end(requestEnd, Outcome.Returned(null), 4, code, null, null)

    @Test fun theServerTookTheMessage() {
        val reply = send()
        assertEquals(listOf(listOf("wxid_a", "hello", 1, 0, null, null)) to listOf(7L), made to queued)
        updated(7, status = 1)
        updated(8, status = 2, serverId = 5)
        assertEquals("still on its way", emptyList<String>(), reply.log)
        updated(7, status = 2, serverId = 9007199254740993)
        updated(7, status = 2, serverId = 9007199254740993)
        ended(0)
        assertEquals(listOf("ok") to SendMessage.Response("9007199254740993"), reply.log to reply.value)
    }

    @Test fun aNoteIsAQuoteOfTheUsersOwn() {
        Apps.code = 0
        val reply = send(content = Element.Text("a < b"), note = "mine & \u0001yours")
        val (xml, to) = Apps.sent
        assertEquals("wxid_a", to)
        val message = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml!!.byteInputStream())
        assertEquals(listOf("a < b", "mine & yours", "wxid_me"), listOf("title", "content", "fromusr").map { message.getElementsByTagName(it).item(0).textContent })
        updated(9, status = 2, serverId = 5)
        assertEquals(SendMessage.Response("5"), reply.value)
        Apps.code = -1
        assertEquals(1, send(note = "x").log.size)
    }

    @Test fun toAGroupAndWithoutAnId() {
        val reply = send(Peer(PeerType.GROUP, "1@chatroom"))
        assertEquals("1@chatroom", made.single()[0])
        updated(7, status = 2)
        assertEquals(SendMessage.Response(null), reply.value)
    }

    @Test fun aRefusalCarriesWeChatsCode() {
        val first = send()
        nextId = 8
        val second = send()
        updated(7, status = 5)
        thread { ended(-1) }.join()
        assertEquals("another request ended on another thread", emptyList<String>(), first.log)
        ended(-44)
        ended(0)
        assertEquals(listOf("rejected -44 WeChat did not send the message"), first.log)
        assertEquals(emptyList<String>(), second.log)
    }

    @Test fun anEarlierRequestMaySendIt() {
        busy = { false }
        val reply = send()
        updated(7, status = 2, serverId = 5)
        assertEquals(SendMessage.Response("5"), reply.value)
    }

    @Test fun aMessageThatWasNotStoredIsNotSent() {
        nextId = -1
        assertEquals(listOf("rejected -1 WeChat did not store the message"), send().log)
        assertEquals(emptyList<Long>(), queued)
    }

    @Test fun whatWeChatThrowsIsPassedOnAndEndsIt() {
        val reply = RecordingReply<SendMessage.Response>()
        busy = { throw IllegalArgumentException("host") }
        assertThrows(IllegalArgumentException::class.java) { handler.handle(FakeContext(), SendMessage.Request(friend, Element.Text("x")), reply) }
        updated(7, status = 2)
        assertEquals("the runtime answers", emptyList<String>(), reply.log)
    }

    @Test fun onlyToFriendsAndGroupsOfTheUser() {
        val wrong = "INVALID_ARGUMENT false"
        val unknown = "NOT_FOUND false"
        val answers = mapOf(
            Peer(PeerType.FRIEND, "wxid_b") to unknown, Peer(PeerType.GROUP, "2@chatroom") to unknown,
            Peer(PeerType.GROUP, "wxid_a") to wrong, Peer(PeerType.FRIEND, "1@chatroom") to wrong, Peer(PeerType.FRIEND, "filehelper") to wrong,
        )
        for ((peer, answer) in answers) assertEquals("$peer", listOf(answer), send(peer).log)
        assertEquals(listOf(wrong), send(content = Element.Other(3)).log)
        assertEquals(emptyList<Any>(), made)
    }

    @Test fun nothingIsSentWithoutTheAccount() {
        val later = listOf("NOT_READY true")
        FakeDatabase.isOpen = false
        assertEquals(later, send().log)
        FakeDatabase.isOpen = true
        host.account = null
        assertEquals(later, send().log)
        val uids = ArrayDeque(listOf("wxid_me", "wxid_other"))
        val changing = object : HostServices {
            override fun uid() = uids.removeFirst()
            override fun account(): Account? = null
        }
        assertEquals("the friends were those of the account before", later, send(handler = handler(changing)).log)
        assertEquals(emptyList<Any>(), made)
    }

    @Test fun aCallThatHasEndedIsForgotten() {
        assertEquals(listOf("CANCELLED false"), send(context = FakeContext().apply { isCanceled = true }).log)
        assertEquals(emptyList<Any>(), made)
        val context = FakeContext()
        val late = send(context = context)
        context.isCanceled = true
        nextId = 8
        send()
        updated(7, status = 2, serverId = 5)
        assertEquals(emptyList<String>(), late.log)
    }

    private companion object {
        val made = mutableListOf<List<Any?>>()
        val queued = mutableListOf<Long>()
        var nextId = 7L
        var busy: () -> Boolean = { true }
    }
}
