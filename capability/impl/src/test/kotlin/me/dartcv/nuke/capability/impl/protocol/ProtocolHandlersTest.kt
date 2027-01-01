package me.dartcv.nuke.capability.impl.protocol

import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.codec.DecodeException
import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.FakeQueries
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.spec.protocol.CgiSend
import me.dartcv.nuke.capability.spec.protocol.ProtoDecode
import me.dartcv.nuke.capability.spec.protocol.ProtoEncode
import me.dartcv.nuke.generated.capability.api.GeneratedContracts
import me.dartcv.nuke.protocol.transport.CgiClient
import me.dartcv.nuke.protocol.transport.CgiFailure
import me.dartcv.nuke.protocol.transport.CgiRequest
import me.dartcv.nuke.protocol.transport.CgiResult
import me.dartcv.nuke.query.defs.ProtocolQueries
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test

class ProtocolHandlersTest {
    private val sent = mutableListOf<CgiRequest>()
    private var answer: CgiResult = CgiResult.Ok(0, 0, null, byteArrayOf())
    private var now = 0L
    private val host = FakeHost()
    private val context = FakeContext()
    private val handler = CgiSendHandler(host, FakeQueries(emptyMap(), "protocol.cgi_send")).also {
        it.client = CgiClient { request, callback -> sent += request; callback(answer) }
        it.limiter = SendLimiter(perCaller = 2, global = 3) { now }
    }

    private fun send(request: CgiSend.Request = CgiSend.Request("/cgi-bin/x", 7, byteArrayOf(18, 0))) =
        RecordingReply<CgiSend.Response>().also { handler.handle(context, request, it) }.also { now += 60_000 }

    @Test fun rawRequests() {
        val body = byteArrayOf(10, 0)
        answer = CgiResult.Ok(4, -2, "too often", body)
        val value = send(CgiSend.Request("/cgi-bin/x", 7, byteArrayOf(18, 0), cmdId = 11, respCmdId = 12)).value!!
        // A refusal in the answer is an answer: the caller gets its body, too.
        assertEquals(listOf(4, -2, "too often"), listOf(value.errType, value.errCode, value.errMsg))
        assertSame(body, value.body)
        val request = sent.single()
        assertEquals(listOf<Any>("/cgi-bin/x", 7, 11, 12), listOf(request.uri, request.cgi, request.cmdId, request.respCmdId))
        assertArrayEquals(byteArrayOf(18, 0), request.body)
    }

    @Test fun failuresAreToldApart() {
        val expected = mapOf(
            CgiFailure.NOT_READY to "NOT_READY true", CgiFailure.UNSUPPORTED to "INVALID_ARGUMENT false",
            CgiFailure.NO_ANSWER to "TIMEOUT false", CgiFailure.MALFORMED to "PROTOCOL_ERROR false",
        )
        assertEquals(CgiFailure.entries.toSet(), expected.keys)
        for ((reason, log) in expected) {
            answer = CgiResult.Failed(reason, "m")
            assertEquals(listOf(log), send().log)
        }
        answer = CgiResult.Rejected(-100, "logged out")
        assertEquals(listOf("rejected -100 logged out"), send().log)
        answer = CgiResult.Rejected(-1, null)
        assertEquals(listOf("rejected -1 WeChat's servers refused the request"), send().log)
        answer = CgiResult.Ok(0, 0, null, ByteArray(700 * 1024 + 1))
        assertEquals(listOf("PROTOCOL_ERROR false"), send().log)
    }

    @Test fun whatIsNotSent() {
        assertEquals(listOf("INVALID_ARGUMENT false"), send(CgiSend.Request("/cgi-bin/x", 1, ByteArray(4 * 1024 * 1024 + 1))).log)
        context.isCanceled = true
        assertEquals(listOf("CANCELLED false"), send().log)
        host.account = null
        assertEquals(listOf("NOT_READY true"), send().log)
        assertEquals(0, sent.size)
    }

    @Test fun sendingHasARate() {
        fun quick() = RecordingReply<CgiSend.Response>().also { handler.handle(context, CgiSend.Request("/cgi-bin/x", 1, byteArrayOf()), it) }.log
        assertEquals(listOf("ok", "ok", "RATE_LIMITED true"), List(3) { quick().single() })
        now = 60_000
        assertEquals(listOf("ok"), quick())
        val shared = SendLimiter(perCaller = 2, global = 3) { 0 }
        assertEquals(listOf(true, true, false, true, false), listOf("a", "a", "a", "b", "b").map { shared.tryAcquire(Caller.Mcp(it)) })
    }

    /** WeChat writes the path into the first line of an HTTP request. */
    @Test fun pathsAreOneWord() {
        val codec = GeneratedContracts.capabilities.single { it.id == "protocol.cgi_send" }.request
        fun accepts(uri: String) = try {
            codec.decode(JSONObject().put("uri", uri).put("cgi", 1).put("body", ""), "$")
            true
        } catch (_: DecodeException) {
            false
        }
        assertEquals(listOf(true, false, false, false, false), listOf("/cgi-bin/x", "cgi-bin/x", "/x y", "/x\n", "/").map(::accepts))
    }

    /** The client asks for them when it sends, so one that is missing here would show on a phone at the earliest. */
    @Test fun declaresTheQueriesOfTheClient() {
        val queries = FakeQueries(emptyMap(), "protocol.cgi_send")
        val needed = listOf(
            ProtocolQueries.RawRequest, ProtocolQueries.RawResponse, ProtocolQueries.MessageBytes, ProtocolQueries.BuildEnvelope, ProtocolQueries.Dispatch,
        )
        needed.forEach { assertFalse(queries.isAvailable(it)) }
    }

    @Test fun convertingNeedsNoNetwork() {
        val decoded = RecordingReply<ProtoDecode.Response>()
        ProtoDecodeHandler().handle(FakeContext(), ProtoDecode.Request(byteArrayOf(8, 5)), decoded)
        assertEquals("{\"1\":5}", decoded.value!!.message.toString())
        val broken = RecordingReply<ProtoDecode.Response>()
        ProtoDecodeHandler().handle(FakeContext(), ProtoDecode.Request(byteArrayOf(8)), broken)
        assertEquals(listOf("INVALID_ARGUMENT false"), broken.log)
        val encoded = RecordingReply<ProtoEncode.Response>()
        ProtoEncodeHandler().handle(FakeContext(), ProtoEncode.Request(JSONObject("{\"1\":5}")), encoded)
        assertArrayEquals(byteArrayOf(8, 5), encoded.value!!.bytes)
    }
}
