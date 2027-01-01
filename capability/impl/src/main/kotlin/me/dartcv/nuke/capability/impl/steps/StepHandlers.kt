package me.dartcv.nuke.capability.impl.steps

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.impl.protocol.ask
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.steps.StepLike
import me.dartcv.nuke.capability.spec.steps.StepRank
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.protocol.codec.ProtoMessage
import me.dartcv.nuke.protocol.codec.ProtoValue
import me.dartcv.nuke.protocol.codec.ProtoWriter
import me.dartcv.nuke.protocol.transport.CgiClient
import me.dartcv.nuke.protocol.transport.CgiRequest
import me.dartcv.nuke.protocol.transport.WeChatCgiClient
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.ProtocolQueries
import me.dartcv.nuke.runtime.annotation.Requires

/** The official account that counts the steps; WeChat's code names it, too. */
private const val STEPS_ACCOUNT = "gh_43f2581f6fd6"

/** What WeChat's page with the ranking asks for when it is opened from the account's chat. */
@CapabilityHandler(StepRank::class)
@Requires(
    queries = [
        ProtocolQueries.RawRequest::class, ProtocolQueries.RawResponse::class, ProtocolQueries.MessageBytes::class,
        ProtocolQueries.BuildEnvelope::class, ProtocolQueries.Dispatch::class,
    ],
)
internal class StepRankHandler(private val host: HostServices, queries: QueryResults) : Handler<Unit, StepRank.Response> {
    /** Replaced in tests. */
    internal var client: CgiClient = WeChatCgiClient(queries)

    override fun handle(ctx: HandlerContext, request: Unit, reply: Reply<StepRank.Response>) {
        if (host.uid() == null) return reply.notReady()
        val body = ProtoWriter().varint(LATEST, 1).string(3, "").string(4, STEPS_ACCOUNT).toByteArray()
        client.ask(CgiRequest("/cgi-bin/mmbiz-bin/rank/getuserranklike", 1042, body), reply) { answer ->
            StepRank.Response(answer.text(RANK_ID), answer.all(ENTRIES).map { entry(ProtoMessage.parse((it as ProtoValue.Bytes).value)) })
        }
    }

    private fun entry(message: ProtoMessage) = StepRank.Entry(
        peer = Peer(PeerType.FRIEND, message.text(1)),
        place = message.number(3),
        steps = message.number(2),
        likes = message.number(4),
        // 0 not liked, 1 liked, 2 the user's own.
        canLike = message.number(5) == 0,
    )

    private fun ProtoMessage.text(field: Int) = bytes(field)?.decodeToString().orEmpty()
    private fun ProtoMessage.number(field: Int) = long(field)?.toInt() ?: 0

    private companion object {
        const val LATEST = 2
        const val ENTRIES = 2
        const val RANK_ID = 7
    }
}

@CapabilityHandler(StepLike::class)
@Requires(
    queries = [
        ProtocolQueries.RawRequest::class, ProtocolQueries.RawResponse::class, ProtocolQueries.MessageBytes::class,
        ProtocolQueries.BuildEnvelope::class, ProtocolQueries.Dispatch::class,
    ],
)
internal class StepLikeHandler(private val host: HostServices, queries: QueryResults) : Handler<StepLike.Request, Unit> {
    /** Replaced in tests. */
    internal var client: CgiClient = WeChatCgiClient(queries)

    override fun handle(ctx: HandlerContext, request: StepLike.Request, reply: Reply<Unit>) {
        if (request.peer.type != PeerType.FRIEND) return reply.err(ErrorCode.INVALID_ARGUMENT, "Only friends have steps")
        if (host.uid() == null) return reply.notReady()
        val body = ProtoWriter().string(2, request.peer.id).string(3, STEPS_ACCOUNT).varint(4, 1).string(5, request.rankId).toByteArray()
        client.ask(CgiRequest("/cgi-bin/mmbiz-bin/rank/addlike", 1041, body), reply) {}
    }
}
