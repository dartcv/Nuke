@file:Suppress("unused") // Found by their types and called by name.

package me.dartcv.nuke.protocol.transport

import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.util.concurrent.Executor
import me.dartcv.nuke.protocol.codec.ProtoWriter
import me.dartcv.nuke.query.MethodsQuery
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.SingleClassQuery
import me.dartcv.nuke.query.SingleFieldQuery
import me.dartcv.nuke.query.SingleMethodQuery
import me.dartcv.nuke.query.defs.ProtocolQueries
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stand-ins for WeChat's messages. */
abstract class Message {
    var bytes: ByteArray? = null
    fun initialProtobufBytes(): ByteArray? = if (bytes === UNREADABLE) error("no bytes") else bytes

    companion object {
        val UNREADABLE = ByteArray(0)
    }
}

class RawRequest(val content: ByteArray) : Message()
class RawResponse : Message()

class Sent(private val number: Int, val message: Message, private val command: Int) {
    fun getFuncId() = number
    fun getCmdId() = command
}

class Expected(val message: Message, private val command: Int) {
    fun getCmdId() = command
}

class Envelope(private val uri: String, private var number: Int, private val sent: Sent, private val expected: Expected, val timeout: Int) {
    fun getUri() = uri
    fun getType() = number
    fun getReqObjImp() = sent
    fun getReqObj(): Sent = error("This fills in the account")
    fun getRespObj() = expected
}

/** WeChat 8.0.81 has its fields in this order. */
class Builder {
    @JvmField var a: Message? = null
    @JvmField var b: Message? = null
    @JvmField var c: String? = null
    @JvmField var d = 0
    @JvmField var e = 0
    @JvmField var f = 0
    @JvmField var g = true
    @JvmField var h = 0
    @JvmField var i = 0
    @JvmField var n: ByteArray? = null

    fun a(): Envelope {
        require(a != null && b != null && !c.isNullOrEmpty() && d > 0)
        return Envelope(c!!, d, Sent(d, a!!, e), Expected(b!!, f), i)
    }
}

/** The same with other names and in another order. */
class OtherBuilder {
    @JvmField var a = 0
    @JvmField var b = 0
    @JvmField var c: Message? = null
    @JvmField var d = 0
    @JvmField var e: Message? = null
    @JvmField var f: Any? = null
    @JvmField var g = 0
    @JvmField var h: String? = null

    fun z() = Envelope(h!!, g, Sent(g, e!!, a), Expected(c!!, d), b)

    companion object {
        @JvmField val DEFAULT = 1
    }
}

class Scene

fun interface Callback {
    fun callback(errType: Int, errCode: Int, errMsg: String?, envelope: Envelope, scene: Scene?): Int
}

object Network {
    val envelopes = mutableListOf<Envelope>()

    /** The numbers of requests as they are sent, and as WeChat's queue tells its listeners that they are over. */
    val started = mutableListOf<Int>()
    val ended = mutableListOf<Int>()

    /** What WeChat does with a request. */
    var answers: (Envelope, Callback) -> Unit = { _, _ -> }
    var isRunning = true

    @JvmStatic fun dispatch(envelope: Envelope, callback: Callback, executor: Executor, push: Boolean): Scene? {
        if (!isRunning) return null
        assertEquals(false, push)
        envelopes += envelope
        started += envelope.getType()
        executor.execute { answers(envelope, callback) }
        ended += envelope.getType()
        return Scene()
    }
}

class WeChatCgiClientTest {
    private class Queries(private val build: Method) : QueryResults {
        override fun isAvailable(query: Query) = true
        override fun clazz(query: SingleClassQuery) = error("unused")
        override fun executable(query: SingleMethodQuery) = error("unused")
        override fun field(query: SingleFieldQuery) = error("unused")
        override fun methods(query: MethodsQuery) = error("unused")
        override fun constructor(query: SingleMethodQuery): Constructor<*> = when (query) {
            ProtocolQueries.RawRequest -> RawRequest::class.java.getDeclaredConstructor(ByteArray::class.java)
            ProtocolQueries.RawResponse -> RawResponse::class.java.getDeclaredConstructor()
            else -> error("unused")
        }

        override fun method(query: SingleMethodQuery): Method = when (query) {
            ProtocolQueries.Dispatch -> Network::class.java.declaredMethods.single { it.name == "dispatch" }
            ProtocolQueries.BuildEnvelope -> build
            ProtocolQueries.MessageBytes -> Message::class.java.getDeclaredMethod("initialProtobufBytes")
            else -> error("unused")
        }
    }

    private val client = WeChatCgiClient(Queries(Builder::class.java.getDeclaredMethod("a")))
    private val results = mutableListOf<CgiResult>()

    init {
        listOf(Network.envelopes, Network.started, Network.ended).forEach { it.clear() }
        Network.isRunning = true
        Network.answers = { _, _ -> }
    }

    private fun send(request: CgiRequest = CgiRequest("/cgi-bin/micromsg-bin/x", 7, byteArrayOf(18, 0))): CgiResult {
        client.send(request) { results += it }
        return results.single()
    }

    /** WeChat puts the bytes into the message that the envelope brought along, and calls back. */
    private fun answer(bytes: ByteArray?, errType: Int = 0, errCode: Int = 0, errMsg: String? = null) {
        Network.answers = { envelope, callback ->
            envelope.getRespObj().message.bytes = bytes
            assertEquals(0, callback.callback(errType, errCode, errMsg, envelope, Scene()))
        }
    }

    private fun baseResponse(code: Long, words: String) = ProtoWriter()
        .bytes(1, ProtoWriter().varint(1, code).bytes(2, ProtoWriter().string(1, words).toByteArray()).toByteArray())
        .varint(2, 9).toByteArray()

    private fun failure(reason: CgiFailure, result: CgiResult): CgiResult.Failed = (result as CgiResult.Failed).also { assertEquals(reason, it.reason) }

    @Test fun sendsOneEnvelopeAndReturnsTheBytes() {
        val body = baseResponse(0, "")
        answer(body)
        val ok = send(CgiRequest("/cgi-bin/micromsg-bin/x", 7, byteArrayOf(18, 0), cmdId = 11, respCmdId = 12)) as CgiResult.Ok
        assertSame(body, ok.body)
        assertEquals(listOf(0, 0, null), listOf(ok.errType, ok.errCode, ok.errMsg))
        // The first envelope only tells the fields apart; it never gets here.
        val envelope = Network.envelopes.single()
        assertEquals("/cgi-bin/micromsg-bin/x", envelope.getUri())
        assertEquals(listOf(7), Network.started)
        assertEquals(listOf(11, 12, 0), listOf(envelope.getReqObjImp().getCmdId(), envelope.getRespObj().getCmdId(), envelope.timeout))
        assertArrayEquals(byteArrayOf(18, 0), (envelope.getReqObjImp().message as RawRequest).content)
    }

    @Test fun findsTheFieldsInAnyOrder() {
        val client = WeChatCgiClient(Queries(OtherBuilder::class.java.getDeclaredMethod("z")))
        answer(byteArrayOf())
        repeat(2) { client.send(CgiRequest("/cgi-bin/y", 8 + it, byteArrayOf(24, 1), cmdId = 3, respCmdId = 4)) { result -> results += result } }
        assertEquals(2, results.filterIsInstance<CgiResult.Ok>().size)
        val envelope = Network.envelopes.last()
        assertEquals("/cgi-bin/y", envelope.getUri())
        assertEquals(listOf(8, 9), Network.started)
        assertEquals(listOf(3, 4, 0), listOf(envelope.getReqObjImp().getCmdId(), envelope.getRespObj().getCmdId(), envelope.timeout))
        assertArrayEquals(byteArrayOf(24, 1), (envelope.getReqObjImp().message as RawRequest).content)
    }

    /** Screens that listen for the number would take the end of this request for that of their own. */
    @Test fun listenersOfTheNumberHearNothing() {
        answer(byteArrayOf())
        send()
        assertEquals(listOf(7) to listOf(0), Network.started to Network.ended)
    }

    /** WeChat does not look into raw answers, so a refusal in one looks like a success to it. */
    @Test fun refusalInTheAnswer() {
        val body = baseResponse(-2, "too often")
        answer(body)
        val ok = send() as CgiResult.Ok
        assertEquals(listOf(4, -2, "too often"), listOf(ok.errType, ok.errCode, ok.errMsg))
        assertSame(body, ok.body)
    }

    @Test fun answersWithoutBaseResponse() {
        for (body in listOf(byteArrayOf(), ProtoWriter().varint(1, 5).toByteArray(), ProtoWriter().string(1, "text").toByteArray())) {
            results.clear()
            answer(body)
            val ok = send() as CgiResult.Ok
            assertEquals(listOf(0, 0, null), listOf(ok.errType, ok.errCode, ok.errMsg))
        }
    }

    @Test fun refusalWithoutAnAnswer() {
        answer(null, 4, -100, "logged out")
        val rejected = send() as CgiResult.Rejected
        assertEquals(-100 to "logged out", rejected.errCode to rejected.errMsg)
    }

    @Test fun networkGivesUp() {
        answer(null, 1, -10087, "")
        val failure = failure(CgiFailure.NO_ANSWER, send())
        assertTrue(failure.message, "error type 1, code -10087" in failure.message)
    }

    @Test fun successWithoutBytesIsNoAnswer() {
        answer(null)
        failure(CgiFailure.NO_ANSWER, send())
    }

    @Test fun networkIsNotRunning() {
        Network.isRunning = false
        failure(CgiFailure.NOT_READY, send())
    }

    @Test fun requestsForLoggingInStayHere() {
        failure(CgiFailure.UNSUPPORTED, send(CgiRequest("/cgi-bin/micromsg-bin/secmanualauth", 701, byteArrayOf())))
        assertEquals(0, Network.envelopes.size)
    }

    @Test fun onlyTheFirstAnswerCounts() {
        Network.answers = { envelope, callback ->
            envelope.getRespObj().message.bytes = byteArrayOf()
            callback.callback(0, 0, null, envelope, Scene())
            callback.callback(3, -1, "", envelope, Scene())
        }
        assertTrue(send() is CgiResult.Ok)
    }

    @Test fun answerOfAnotherRequest() {
        Network.answers = { _, callback -> callback.callback(0, 0, null, Envelope("/", 1, Sent(1, RawResponse(), 0), Expected(RawResponse(), 0), 0), Scene()) }
        failure(CgiFailure.MALFORMED, send())
    }

    @Test fun answersThatCannotBeRead() {
        for (body in listOf(byteArrayOf(10, 5, 1), Message.UNREADABLE)) {
            results.clear()
            answer(body)
            failure(CgiFailure.MALFORMED, send())
        }
    }

    /** What WeChat's queue throws at the caller is not an answer; the capability's caller sees it as a defect. */
    @Test fun queueThrows() {
        Network.answers = { _, _ -> error("queue") }
        assertThrows(IllegalStateException::class.java) { send() }
        assertEquals(0, results.size)
    }
}
