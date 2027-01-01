package me.dartcv.nuke.capability.impl.payment

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.payment.OpenRedPacket
import me.dartcv.nuke.capability.spec.payment.OpenRedPacket.State
import me.dartcv.nuke.capability.spi.Bootstrappable
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.service.Account
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.SingleMethodQuery
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.query.defs.PaymentQueries
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.HookService
import org.json.JSONObject
import java.lang.reflect.Constructor
import java.net.URLDecoder

/**
 * Opens a red packet with the two requests that WeChat's page sends: the first asks what is left and gives a ticket, the second, with
 * the ticket, takes the user's share.
 */
@CapabilityHandler(OpenRedPacket::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class,
        AccountQueries.Select::class, MessageQueries.ByServerId::class, MessageQueries.Queue::class, MessageQueries.Enqueue::class,
        MessageQueries.RequestEnd::class, PaymentQueries.RedPacketAsked::class, PaymentQueries.RedPacketOpened::class,
        PaymentQueries.NewUnionAsk::class, PaymentQueries.NewUnionOpen::class,
    ],
)
internal class OpenRedPacketHandler(hooks: HookService, private val host: HostServices, private val queries: QueryResults) :
    Handler<OpenRedPacket.Request, OpenRedPacket.Response>, Bootstrappable {
    private val queue = PaymentQueue(hooks, queries, PaymentQueries.RedPacketAsked, PaymentQueries.RedPacketOpened)

    private class Call(val ctx: HandlerContext, val reply: Reply<OpenRedPacket.Response>, val account: Account, val chat: String, val packet: Packet)

    private class Packet(val url: String, val id: String, val channel: Int, val isUnion: Boolean)

    override fun bootstrap() = queue.bootstrap()

    override fun handle(ctx: HandlerContext, request: OpenRedPacket.Request, reply: Reply<OpenRedPacket.Response>) {
        val account = host.account() ?: return reply.notReady()
        val message = PaymentMessage.find(queries, request.peer, request.msgId, StoredMessage.RED_PACKET, reply) ?: return
        val url = message["nativeurl"]
        val packetId = if (url.startsWith(ORDINARY)) url.parameter("sendid") else ""
        if (packetId.isEmpty()) return reply.err(ErrorCode.INVALID_ARGUMENT, "That is a red packet of a kind that only WeChat's page opens")
        val receiver = message["exclusive_recv_username"]
        if (receiver.isNotEmpty() && receiver != account.uid) return reply.ok(OpenRedPacket.Response(State.NOT_FOR_USER, 0))

        val packet = Packet(url, packetId, url.parameter("channelid").toIntOrNull() ?: 1, message["sceneid"] == UNION)
        val call = Call(ctx, reply, account, request.peer.id, packet)
        queue.send(newAsk(packet, request.peer.id, inGroup = request.peer.type == PeerType.GROUP), reply) { asked(call, it) }
    }

    private fun asked(call: Call, end: PaymentQueue.End) {
        val reply = call.reply
        // Nothing has been opened yet, so that it can be tried again.
        if (!end.isAnswered) return reply.err(ErrorCode.NOT_READY, "WeChat Pay was not reached", retryable = true)
        val answer = end.answer ?: return reply.hostRejected(end.hostCode, end.message)
        stateOf(answer)?.let { return reply.ok(OpenRedPacket.Response(it, 0)) }
        val ticket = answer.optString("timingIdentifier")
        if (ticket.isEmpty()) return reply.hostRejected(0, answer.optString("statusMess").ifBlank { "WeChat Pay gave no ticket for the red packet" })
        // Whoever asked has given up by now and may count it as done, or somebody else is logged in.
        if (call.ctx.isCanceled || host.uid() != call.account.uid) return reply.err(ErrorCode.CANCELLED, "The call ended before the red packet was opened")
        queue.send(newOpen(call, ticket), reply) { opened(reply, it) }
    }

    private fun opened(reply: Reply<OpenRedPacket.Response>, end: PaymentQueue.End) {
        if (!end.isAnswered) return reply.err(ErrorCode.TIMEOUT, "WeChat Pay did not answer; the red packet may be open all the same")
        val answer = end.answer ?: return reply.hostRejected(end.hostCode, end.message)
        val amount = answer.optLong("amount")
        if (answer.optInt("receiveStatus") == RECEIVED && amount > 0) return reply.ok(OpenRedPacket.Response(State.TAKEN, amount))
        val state = stateOf(answer) ?: return reply.hostRejected(0, answer.optString("statusMess").ifBlank { "WeChat Pay did not say what was in it" })
        reply.ok(OpenRedPacket.Response(state, 0))
    }

    /** Why there is nothing to open; null when there is. */
    private fun stateOf(answer: JSONObject): State? = when (answer.optInt("receiveStatus")) {
        RECEIVED -> State.TAKEN_BEFORE
        NOT_ALLOWED -> State.NOT_FOR_USER
        else -> when (answer.optInt("hbStatus")) {
            ALL_TAKEN -> State.EMPTY
            TOO_OLD -> State.EXPIRED
            else -> null
        }
    }

    /** The arguments are those that WeChat's page gives. */
    private fun newAsk(packet: Packet, chat: String, inGroup: Boolean): Any {
        val arguments = arrayOf<Any?>(PLAIN, packet.channel, packet.id, packet.url, if (inGroup) 0 else 1, VERSION)
        return if (packet.isUnion) queries.constructor(PaymentQueries.NewUnionAsk).create(*arguments)
        else constructorOf(PaymentQueries.RedPacketAsked, arguments.size + 1).create(*arguments, chat)
    }

    /** The name and the picture are for the list of those who took a share. The last argument is of a question WeChat never asks here. */
    private fun newOpen(call: Call, ticket: String): Any {
        val (packet, account) = call.packet to call.account
        val arguments = arrayOf<Any?>(
            PLAIN, packet.channel, packet.id, packet.url, account.avatarUrls.firstOrNull(), account.nickname.orEmpty(), call.chat, VERSION, ticket, "",
        )
        val constructor = if (packet.isUnion) queries.constructor(PaymentQueries.NewUnionOpen) else constructorOf(PaymentQueries.RedPacketOpened, arguments.size)
        return constructor.create(*arguments)
    }

    private fun constructorOf(answer: SingleMethodQuery, parameters: Int): Constructor<*> =
        queries.method(answer).declaringClass.declaredConstructors.single { it.parameterCount == parameters }

    /** From the query of an address; empty when it is not there. */
    private fun String.parameter(name: String): String =
        substringAfter('?', "").split('&').firstOrNull { it.startsWith("$name=") }?.let { URLDecoder.decode(it.substringAfter('='), "UTF-8") }.orEmpty()

    private fun Constructor<*>.create(vararg arguments: Any?): Any = apply { isAccessible = true }.newInstance(*arguments)

    private companion object {
        /** Where the red packets of chats lead; those of companies, of Hong Kong and of games have other pages with other requests. */
        const val ORDINARY = "wxpay://c2cbizmessagehandler/hongbao/receivehongbao"
        const val UNION = "1005"
        const val PLAIN = 1
        const val VERSION = "v1.0"

        /** receiveStatus */
        const val NOT_ALLOWED = 1
        const val RECEIVED = 2

        /** hbStatus */
        const val ALL_TAKEN = 4
        const val TOO_OLD = 5
    }
}
