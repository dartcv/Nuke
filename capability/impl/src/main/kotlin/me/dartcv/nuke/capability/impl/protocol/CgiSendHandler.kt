package me.dartcv.nuke.capability.impl.protocol

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.spec.protocol.CgiSend
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.protocol.transport.CgiClient
import me.dartcv.nuke.protocol.transport.CgiFailure
import me.dartcv.nuke.protocol.transport.CgiRequest
import me.dartcv.nuke.protocol.transport.CgiResult
import me.dartcv.nuke.protocol.transport.WeChatCgiClient
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.ProtocolQueries
import me.dartcv.nuke.runtime.annotation.Requires

/** Requests within a minute, for one caller and for all of them. Any thread. */
internal class SendLimiter(private val perCaller: Int = 10, private val global: Int = 30, private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private val sent = ArrayDeque<Pair<Long, Caller>>()

    @Synchronized
    fun tryAcquire(caller: Caller): Boolean {
        val time = now()
        while (sent.isNotEmpty() && time - sent.first().first >= 60_000) sent.removeFirst()
        if (sent.size >= global || sent.count { it.second == caller } >= perCaller) return false
        sent += time to caller
        return true
    }
}

/** Sends what a caller put together by hand, within the limits of docs/08 section 6. */
@CapabilityHandler(CgiSend::class)
@Requires(
    queries = [
        ProtocolQueries.RawRequest::class, ProtocolQueries.RawResponse::class, ProtocolQueries.MessageBytes::class,
        ProtocolQueries.BuildEnvelope::class, ProtocolQueries.Dispatch::class,
    ],
)
internal class CgiSendHandler(private val host: HostServices, queries: QueryResults) : Handler<CgiSend.Request, CgiSend.Response> {
    /** Replaced in tests. */
    internal var client: CgiClient = WeChatCgiClient(queries)
    internal var limiter = SendLimiter()

    override fun handle(ctx: HandlerContext, request: CgiSend.Request, reply: Reply<CgiSend.Response>) {
        if (request.body.size > MAX_REQUEST) return reply.err(ErrorCode.INVALID_ARGUMENT, "The body has more than $MAX_REQUEST bytes")
        // WeChat may hold the request back and send it for whoever logs in next.
        if (host.uid() == null) return reply.notReady()
        if (!limiter.tryAcquire(ctx.caller)) return reply.err(ErrorCode.RATE_LIMITED, "Too many raw requests within a minute", retryable = true)
        if (ctx.isCanceled) return reply.err(ErrorCode.CANCELLED, "The call ended before the request was sent")
        client.send(CgiRequest(request.uri, request.cgi, request.body, request.cmdId, request.respCmdId)) { result ->
            // Nothing may be thrown into WeChat's callback.
            try {
                answer(result, reply)
            } catch (t: Throwable) {
                reply.fail(t)
            }
        }
    }

    private fun answer(result: CgiResult, reply: Reply<CgiSend.Response>) = when (result) {
        is CgiResult.Ok ->
            if (result.body.size > MAX_RESPONSE) reply.err(ErrorCode.PROTOCOL_ERROR, "The answer has more than $MAX_RESPONSE bytes")
            else reply.ok(CgiSend.Response(result.errType, result.errCode, result.errMsg, result.body))
        is CgiResult.Rejected -> reply.hostRejected(result.errCode, result.errMsg ?: "WeChat's servers refused the request")
        is CgiResult.Failed -> when (result.reason) {
            CgiFailure.NOT_READY -> reply.err(ErrorCode.NOT_READY, result.message, retryable = true)
            CgiFailure.UNSUPPORTED -> reply.err(ErrorCode.INVALID_ARGUMENT, result.message)
            CgiFailure.NO_ANSWER -> reply.err(ErrorCode.TIMEOUT, result.message)
            CgiFailure.MALFORMED -> reply.err(ErrorCode.PROTOCOL_ERROR, result.message)
        }
    }

    private companion object {
        const val MAX_REQUEST = 4 * 1024 * 1024

        /** Base64 makes a third more of it, and MCP clients get no answer that is much larger. */
        const val MAX_RESPONSE = 700 * 1024
    }
}
