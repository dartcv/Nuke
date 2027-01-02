package me.dartcv.nuke.capability.impl.payment

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.impl.protocol.askThen
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.payment.OpenGift
import me.dartcv.nuke.capability.spec.payment.OpenGift.State
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.protocol.codec.ProtoMessage
import me.dartcv.nuke.protocol.codec.ProtoWriter
import me.dartcv.nuke.protocol.transport.CgiClient
import me.dartcv.nuke.protocol.transport.CgiRequest
import me.dartcv.nuke.protocol.transport.WeChatCgiClient
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.query.defs.ProtocolQueries
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Opens a gift with the request that WeChat's page sends. Accepting it is another one, with the user's address, which is never sent here.
 * The message stays as it is: WeChat asks for the state of a gift by itself when a chat shows it.
 */
@CapabilityHandler(OpenGift::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, MessageQueries.ByServerId::class, ProtocolQueries.RawRequest::class,
        ProtocolQueries.RawResponse::class, ProtocolQueries.MessageBytes::class, ProtocolQueries.BuildEnvelope::class, ProtocolQueries.Dispatch::class,
    ],
)
internal class OpenGiftHandler(private val host: HostServices, private val queries: QueryResults) : Handler<OpenGift.Request, OpenGift.Response> {
    /** Replaced in tests. */
    internal var client: CgiClient = WeChatCgiClient(queries)

    override fun handle(ctx: HandlerContext, request: OpenGift.Request, reply: Reply<OpenGift.Response>) {
        val uid = host.uid() ?: return reply.notReady()
        val gift = PaymentMessage.find(queries, request.peer, request.msgId, StoredMessage.GIFTS, "ecsgift", reply) ?: return
        val order = gift["orderid"].toULongOrNull()?.toLong()
        if (gift["subtype"] !in FROM_PEOPLE || order == null) return reply.err(ErrorCode.INVALID_ARGUMENT, "That is a gift of a kind that only WeChat's page opens")
        if (gift["disable_receive"] !in NOT_DISABLED) return reply.err(ErrorCode.INVALID_ARGUMENT, "WeChat lets nobody open that gift here")
        val method = gift["takemethod"]
        if (gift.isOwn || method == EXCLUSIVE && gift["recvusername"] != uid) return reply.ok(OpenGift.Response(State.NOT_FOR_USER, ""))

        val body = ProtoWriter().varint(2, order).varint(3, if (request.peer.type == PeerType.GROUP) 1 else 0).string(4, gift["appmsg_sign"]).varint(5, VERSION)
        client.askThen(CgiRequest("/cgi-bin/mmbiz-bin/mmec_takepresent", 24172, body.toByteArray()), reply) { opened(it, method == DRAW, reply) }
    }

    private fun opened(answer: ProtoMessage, isDraw: Boolean, reply: Reply<OpenGift.Response>) {
        val status = answer.message(4)
        val words = (status?.bytes(1) ?: answer.bytes(5))?.decodeToString().orEmpty()
        val isDone = answer.long(2) == 1L
        val state = when (val number = status?.long(4) ?: 0) {
            OPENED -> State.TAKEN
            ACCEPTED -> State.TAKEN_BEFORE
            in INVALID -> State.GONE
            // The others, some of them only for draws, have no name in WeChat's code.
            else -> if (isDraw && (isDone || number != 0L)) State.JOINED else if (isDone) State.TAKEN else null
        }
        if (state != null) reply.ok(OpenGift.Response(state, words)) else reply.hostRejected(0, words.ifBlank { "WeChat did not say that the gift is the user's" })
    }

    private companion object {
        /** The subtypes of gifts between people; those of companies have pages of their own. */
        val FROM_PEOPLE = setOf("1", "2")
        val NOT_DISABLED = setOf("", "0")

        /** takemethod; other gifts go to whoever is first. */
        const val DRAW = "1"
        const val EXCLUSIVE = "2"

        /** What the page gives as the version of its request. */
        const val VERSION = 1L

        /** giftstatus: opened but not accepted yet, accepted, and what WeChat calls invalid. */
        const val OPENED = 3L
        const val ACCEPTED = 1L
        val INVALID = setOf(2L, 4L)
    }
}
