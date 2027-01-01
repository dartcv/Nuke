package me.dartcv.nuke.capability.impl.protocol

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.spec.protocol.ProtoDecode
import me.dartcv.nuke.capability.spec.protocol.ProtoEncode
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.protocol.codec.ProtoException
import me.dartcv.nuke.protocol.codec.ProtoJson
import me.dartcv.nuke.protocol.codec.ProtoMessage

@CapabilityHandler(ProtoDecode::class)
internal class ProtoDecodeHandler : Handler<ProtoDecode.Request, ProtoDecode.Response> {
    override fun handle(ctx: HandlerContext, request: ProtoDecode.Request, reply: Reply<ProtoDecode.Response>) {
        val message = try {
            ProtoMessage.parse(request.bytes)
        } catch (e: ProtoException) {
            return reply.err(ErrorCode.INVALID_ARGUMENT, e.message!!)
        }
        val mode = when (request.mode) {
            ProtoDecode.Mode.STRICT -> ProtoJson.Mode.STRICT
            ProtoDecode.Mode.LENIENT -> ProtoJson.Mode.LENIENT
        }
        reply.ok(ProtoDecode.Response(ProtoJson.encode(message, mode)))
    }
}

@CapabilityHandler(ProtoEncode::class)
internal class ProtoEncodeHandler : Handler<ProtoEncode.Request, ProtoEncode.Response> {
    override fun handle(ctx: HandlerContext, request: ProtoEncode.Request, reply: Reply<ProtoEncode.Response>) {
        val message = try {
            ProtoJson.decode(request.message)
        } catch (e: IllegalArgumentException) {
            return reply.err(ErrorCode.INVALID_ARGUMENT, e.message!!)
        }
        reply.ok(ProtoEncode.Response(message.encode()))
    }
}
