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
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.hook.Outcome
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class SendAppHandlerTest {
    class Table {
        fun update(id: Long, message: FakeMessage, tell: Boolean) = 0
    }

    object Apps {
        var parsed: String? = null
        var sent: List<Any?> = emptyList()
        var code = 0
        @JvmStatic fun parse(xml: String): StringBuilder? = if (xml.contains("<msg>")) StringBuilder(xml).also { parsed = xml } else null
        @JvmStatic fun send(app: StringBuilder, id: String, name: String, to: String, path: String?, picture: ByteArray?): Result {
            sent = listOf(app.toString(), to)
            return Result(code, 9)
        }
    }

    class Result(@JvmField val first: Int, @JvmField val second: Long)

    class Queue {
        fun onSceneEnd(kind: Int, code: Int, text: String?, request: Any?) = Unit
    }

    private val hooks = FakeHooks()
    private val update = methodOf(Table::class.java, "update")
    private val end = methodOf(Queue::class.java, "onSceneEnd")
    private val queries = FakeQueries(
        FakeDatabase.queries + mapOf(
            MessageQueries.ParseApp to methodOf(Apps::class.java, "parse"),
            MessageQueries.SendApp to methodOf(Apps::class.java, "send"),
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
    }

    private fun send(xml: String = "<msg><appmsg/></msg>") =
        RecordingReply<SendApp.Response>().also { handler.handle(FakeContext(), SendApp.Request(friend, xml), it) }

    @Test fun sendsXmlAndWaitsForTheServer() {
        val reply = send()
        assertEquals(listOf("<msg><appmsg/></msg>", "wxid_a"), Apps.sent)
        hooks.end(update, Outcome.Returned(1), 9L, FakeMessage(status = 2, serverId = 5, isSend = 1), true)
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
