package me.dartcv.nuke.capability.impl.payment

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.payment.AcceptTransfer
import me.dartcv.nuke.capability.spec.payment.AcceptTransfer.State
import me.dartcv.nuke.capability.spi.Bootstrappable
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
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

/**
 * Accepts a transfer with the requests that WeChat's page sends: it asks how the transfer is and where the user gets money, accepts,
 * and asks again whether that has worked.
 */
@CapabilityHandler(AcceptTransfer::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, MessageQueries.ByServerId::class, MessageQueries.Queue::class,
        MessageQueries.Enqueue::class, MessageQueries.RequestEnd::class, PaymentQueries.TransferAsked::class, PaymentQueries.TransferAnswered::class,
    ],
)
internal class AcceptTransferHandler(hooks: HookService, private val host: HostServices, private val queries: QueryResults) :
    Handler<AcceptTransfer.Request, AcceptTransfer.Response>, Bootstrappable {
    private val queue = PaymentQueue(hooks, queries, PaymentQueries.TransferAsked, PaymentQueries.TransferAnswered)

    private class Call(val ctx: HandlerContext, val reply: Reply<AcceptTransfer.Response>, val uid: String, val chat: String, val group: String?, val transfer: PaymentMessage)

    override fun bootstrap() = queue.bootstrap()

    override fun handle(ctx: HandlerContext, request: AcceptTransfer.Request, reply: Reply<AcceptTransfer.Response>) {
        val uid = host.uid() ?: return reply.notReady()
        val transfer = PaymentMessage.find(queries, request.peer, request.msgId, StoredMessage.TRANSFER, reply) ?: return
        if (transfer["paysubtype"] !in OFFERS || transfer["transferid"].isEmpty()) {
            return reply.err(ErrorCode.INVALID_ARGUMENT, "That message does not offer a transfer, but tells what became of one")
        }
        val receiver = transfer["receiver_username"]
        if (transfer.isOwn || receiver.isNotEmpty() && receiver != uid) return reply.ok(AcceptTransfer.Response(State.NOT_FOR_USER, 0))
        val call = Call(ctx, reply, uid, request.peer.id, request.peer.id.takeIf { request.peer.type == PeerType.GROUP }, transfer)
        queue.send(newQuestion(call), reply) { asked(call, it) }
    }

    private fun asked(call: Call, end: PaymentQueue.End) {
        val reply = call.reply
        // Nothing has been accepted yet, so that it can be tried again.
        if (!end.isAnswered) return reply.err(ErrorCode.NOT_READY, "WeChat Pay was not reached", retryable = true)
        val answer = end.answer ?: return reply.hostRejected(end.hostCode, end.message)
        val amount = answer.optLong("fee")
        if (answer.optBoolean("is_payer") || call.group != null && answer.optInt("trade_mem_type") != PARTY) {
            return reply.ok(AcceptTransfer.Response(State.NOT_FOR_USER, amount))
        }
        when (answer.optInt("trans_status")) {
            WAITING -> Unit
            ACCEPTED -> return reply.ok(AcceptTransfer.Response(State.ACCEPTED_BEFORE, amount))
            else -> return reply.ok(AcceptTransfer.Response(State.GONE, amount))
        }
        // Whoever asked has given up by now and may count it as done, or somebody else is logged in.
        if (call.ctx.isCanceled || host.uid() != call.uid) return reply.err(ErrorCode.CANCELLED, "The call ended before the transfer was accepted")
        queue.send(newConfirmation(call, answer), reply) { confirmed(call, it, amount) }
    }

    private fun confirmed(call: Call, end: PaymentQueue.End, amount: Long) {
        val reply = call.reply
        if (!end.isAnswered) return reply.err(ErrorCode.TIMEOUT, "WeChat Pay did not answer; the transfer may be accepted all the same")
        end.answer ?: return reply.hostRejected(end.hostCode, end.message)
        // WeChat Pay also agrees when it first wants the user to read or choose something.
        queue.send(newQuestion(call), reply) { last ->
            when (last.answer?.optInt("trans_status")) {
                null -> reply.err(ErrorCode.TIMEOUT, "WeChat Pay did not tell whether the transfer is accepted now")
                ACCEPTED -> reply.ok(AcceptTransfer.Response(State.ACCEPTED, amount))
                else -> reply.hostRejected(0, "WeChat Pay wants the user to accept this transfer on its page")
            }
        }
    }

    /** The arguments are those that WeChat's page gives. */
    private fun newQuestion(call: Call): Any = with(call) {
        create(PaymentQueries.TransferAsked, 0, transfer["transcationid"], transfer["transferid"], transfer["invalidtime"].toIntOrNull() ?: 0, group, transfer["attach"])
    }

    private fun newConfirmation(call: Call, answer: JSONObject): Any = with(call) {
        val (channel, card) = channelOf(answer)
        create(
            PaymentQueries.TransferAnswered, transfer["transcationid"], transfer["transferid"], transfer["total_fee"].toIntOrNull() ?: 0, "confirm", chat,
            transfer["invalidtime"].toIntOrNull() ?: 0, group, channel, card, null, 0L, transfer["payer_username"].ifEmpty { chat }, transfer["attach"],
        )
    }

    /** Where the money goes, as the page chooses it before the user does: the server's choice or the first that works, with the bank card's id. */
    private fun channelOf(answer: JSONObject): Pair<Int, String> {
        val account = answer.optJSONObject("recv_account_info") ?: return BALANCE to ""
        val chosen = account.optInt("default_recv_channel_type")
        if (chosen != 0) return chosen to account.optString("default_bind_serial")
        val channels = account.optJSONArray("recv_channel") ?: return BALANCE to ""
        val first = (0 until channels.length()).mapNotNull(channels::optJSONObject).firstOrNull { it.optInt("recv_channel_avail_state") == 1 }
        return if (first == null) BALANCE to "" else first.optInt("recv_channel_type") to first.optString("bind_serial")
    }

    private fun create(request: SingleMethodQuery, vararg arguments: Any?): Any =
        queries.method(request).declaringClass.declaredConstructors.single { it.parameterCount == arguments.size }.apply { isAccessible = true }.newInstance(*arguments)

    private companion object {
        /** paysubtype; the others tell that the transfer was accepted or went back. */
        val OFFERS = setOf("1", "7")

        /** trade_mem_type, in groups: one of the two between whom the money goes. */
        const val PARTY = 1

        /** recv_channel_type, when WeChat Pay names none. */
        const val BALANCE = 1

        /** trans_status */
        const val WAITING = 2000
        const val ACCEPTED = 2001
    }
}
