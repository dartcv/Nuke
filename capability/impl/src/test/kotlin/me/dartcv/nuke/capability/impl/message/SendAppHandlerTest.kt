package me.dartcv.nuke.capability.impl.message

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeDatabase
import me.dartcv.nuke.capability.impl.FakeHooks
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.impl.methodOf
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.SendApp
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.hook.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class SendAppHandlerTest {
    class Table {
        fun insert(message: FakeMessage, replace: Boolean, tell: Boolean) = 0L
        fun update(id: Long, message: FakeMessage, tell: Boolean) = 0
    }

    object Apps {
        var parsed: String? = null
        var sent: List<Any?> = emptyList()
        var code = 0
        var storedAs: Long? = 9

        /** What WeChat does before it returns. */
        var meanwhile = {}
        @JvmStatic fun parse(xml: String): StringBuilder? = if (xml.contains("<msg>")) StringBuilder(xml).also { parsed = xml } else null
        @JvmStatic fun send(app: StringBuilder, id: String, name: String, to: String, path: String?, picture: ByteArray?): Result {
            sent = listOf(app.toString(), to)
            meanwhile()
            return Result(code, storedAs)
        }
    }

    class Result(@JvmField val first: Int, @JvmField val second: Long?)

    class Queue {
        fun onSceneEnd(kind: Int, code: Int, text: String?, request: Any?) = Unit
    }

    private val hooks = FakeHooks()
    private val insert = methodOf(Table::class.java, "insert")
    private val update = methodOf(Table::class.java, "update")
    private val end = methodOf(Queue::class.java, "onSceneEnd")
    private val queries = FakeQueries(
        FakeDatabase.queries + mapOf(
            MessageQueries.ParseApp to methodOf(Apps::class.java, "parse"),
            MessageQueries.SendApp to methodOf(Apps::class.java, "send"),
            MessageQueries.Insert to insert,
            MessageQueries.Update to update,
            MessageQueries.RequestEnd to end,
        ),
        "message.send_app",
    )
    private val host = FakeHost()
    private val handler = SendAppHandler(hooks.service, host, queries).apply { bootstrap() }
    private val friend = Peer(PeerType.FRIEND, "wxid_a")

    @Before fun reset() {
        FakeDatabase.reset()
        FakeDatabase.tables["rcontact"] = listOf(listOf("wxid_a", null, "A", null))
        Apps.parsed = null
        Apps.sent = emptyList()
        Apps.code = 0
        Apps.storedAs = 9
        Apps.meanwhile = {}
    }

    private fun send(xml: String = "<msg><appmsg/></msg>", ctx: FakeContext = FakeContext()) =
        RecordingReply<SendApp.Response>().also { handler.handle(ctx, SendApp.Request(friend, xml), it) }

    /** A part of WeChat has taken the message and tells no id; it stores and sends it on threads of its own. */
    private fun sendLater(ctx: FakeContext = FakeContext()) = Apps.run { storedAs = null }.let { send(ctx = ctx) }

    private fun elsewhere(action: () -> Unit) {
        var failure: Throwable? = null
        Thread(action).apply { setUncaughtExceptionHandler { _, e -> failure = e } }.apply { start() }.join()
        failure?.let { throw it }
    }

    private fun stored(id: Long, message: FakeMessage = quote()) = hooks.end(insert, Outcome.Returned(id), message, false, true)

    private fun updated(id: Long, status: Int, serverId: Long = 0) = hooks.end(update, Outcome.Returned(1), id, quote(status, serverId), true)

    private fun quote(status: Int = 1, serverId: Long = 0, talker: String = "wxid_a", type: Int = StoredMessage.QUOTE, isSend: Int = 1) =
        FakeMessage(talker = talker, type = type, status = status, serverId = serverId, isSend = isSend)

    @Test fun sendsXmlAndWaitsForTheServer() {
        val reply = send()
        assertEquals(listOf("<msg><appmsg/></msg>", "wxid_a"), Apps.sent)
        hooks.end(update, Outcome.Returned(1), 9L, FakeMessage(status = 2, serverId = 5, isSend = 1), true)
        assertEquals(SendApp.Response("5"), reply.value)
    }

    @Test fun waitsForAMessageThatWeChatStoresLater() {
        val reply = sendLater()
        assertEquals(emptyList<String>(), reply.log)
        elsewhere { stored(7) }
        elsewhere { updated(7, status = 1) }
        assertEquals(emptyList<String>(), reply.log)
        elsewhere { updated(7, status = 2, serverId = 5) }
        assertEquals(SendApp.Response("5") to listOf("ok"), reply.value to reply.log)
    }

    /** Whoever sends these tells nobody why it failed, at least not on the thread that stores it. */
    @Test fun hearsAtOnceThatOneStoredLaterFailed() {
        val reply = sendLater()
        elsewhere { stored(7); updated(7, status = 5) }
        assertEquals(listOf("rejected 0 WeChat did not send the message"), reply.log)
    }

    @Test fun hearsThatOneWasNotStoredLater() {
        val reply = sendLater()
        elsewhere { stored(-1) }
        assertEquals(listOf("rejected 0 WeChat did not store the message"), reply.log)
    }

    @Test fun takesNoOtherMessageForIt() {
        val reply = sendLater()
        elsewhere {
            stored(1, quote(type = StoredMessage.TEXT))
            stored(2, quote(talker = "wxid_b"))
            stored(3, quote(isSend = 0))
            for (id in 1L..3) updated(id, status = 2)
        }
        assertEquals(emptyList<String>(), reply.log)
        elsewhere { stored(4); updated(4, status = 2, serverId = 5) }
        assertEquals(SendApp.Response("5"), reply.value)
    }

    @Test fun messagesToOneChatKeepTheirOrder() {
        val given = FakeContext()
        val (forgotten, first, second) = listOf(sendLater(given).also { given.isCanceled = true }, sendLater(), sendLater())
        elsewhere { stored(1); stored(2); updated(2, status = 2, serverId = 6); updated(1, status = 2, serverId = 5) }
        assertEquals(listOf(null, SendApp.Response("5"), SendApp.Response("6")), listOf(forgotten.value, first.value, second.value))
    }

    /** The request may be at work before WeChat returns. */
    @Test fun aQuickServerIsNotMissed() {
        Apps.meanwhile = { stored(9); elsewhere { updated(9, status = 2, serverId = 5) } }
        assertEquals(listOf("ok"), send().log)
    }

    @Test fun aRefusalOfTheServerHasItsCode() {
        val reply = send()
        updated(9, status = 5)
        assertEquals(emptyList<String>(), reply.log)
        hooks.end(end, Outcome.Returned(null), 4, -44, null, null)
        assertEquals(listOf("rejected -44 WeChat did not send the message"), reply.log)
    }

    @Test fun whatWeChatThrewIsNotWaitedFor() {
        Apps.meanwhile = { throw IllegalStateException() }
        assertThrows(IllegalStateException::class.java) { send() }
        Apps.meanwhile = {}
        val reply = sendLater()
        elsewhere { stored(7); updated(7, status = 2, serverId = 5) }
        assertEquals(SendApp.Response("5"), reply.value)
    }

    @Test fun badXmlIsRefused() {
        assertEquals(listOf("INVALID_ARGUMENT false"), send("<bad/>").log)
        assertEquals(emptyList<Any?>(), Apps.sent)
    }

    @Test fun refusalCarriesHostCode() {
        Apps.code = -44
        assertEquals(listOf("rejected -44 WeChat did not store the message"), send().log)
    }
}
