package me.dartcv.nuke.capability.impl.protocol

import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.protocol.codec.ProtoException
import me.dartcv.nuke.protocol.codec.ProtoMessage
import me.dartcv.nuke.protocol.transport.CgiClient
import me.dartcv.nuke.protocol.transport.CgiFailure
import me.dartcv.nuke.protocol.transport.CgiRequest
import me.dartcv.nuke.protocol.transport.CgiResult

/** Sends [request] and hands [reply] what [read] makes of the message that came back; whatever went wrong becomes its error. */
internal fun <R : Any> CgiClient.ask(request: CgiRequest, reply: Reply<R>, read: (ProtoMessage) -> R) = askThen(request, reply) { reply.ok(read(it)) }

/** The same, where [use] answers the [reply] itself. */
internal fun <R : Any> CgiClient.askThen(request: CgiRequest, reply: Reply<R>, use: (ProtoMessage) -> Unit) = send(request) { result ->
    // Nothing may be thrown into WeChat's callback.
    try {
        when (result) {
            is CgiResult.Ok ->
                if (result.errType != 0 || result.errCode != 0) reply.hostRejected(result.errCode, result.errMsg ?: REFUSED)
                else use(ProtoMessage.parse(result.body))
            is CgiResult.Rejected -> reply.hostRejected(result.errCode, result.errMsg ?: REFUSED)
            is CgiResult.Failed -> when (result.reason) {
                CgiFailure.NOT_READY -> reply.err(ErrorCode.NOT_READY, result.message, retryable = true)
                CgiFailure.UNSUPPORTED -> reply.err(ErrorCode.UNAVAILABLE, result.message)
                CgiFailure.NO_ANSWER -> reply.err(ErrorCode.TIMEOUT, result.message)
                CgiFailure.MALFORMED -> reply.err(ErrorCode.PROTOCOL_ERROR, result.message)
            }
        }
    } catch (e: ProtoException) {
        reply.err(ErrorCode.PROTOCOL_ERROR, "The answer cannot be read")
    } catch (t: Throwable) {
        reply.fail(t)
    }
}

private const val REFUSED = "WeChat's servers refused the request"
