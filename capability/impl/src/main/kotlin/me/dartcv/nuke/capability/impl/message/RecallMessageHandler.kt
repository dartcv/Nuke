package me.dartcv.nuke.capability.impl.message

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.spec.message.RecallMessage
import me.dartcv.nuke.capability.spi.Bootstrappable
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.host.service.recallNote
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.HookService
import java.util.concurrent.ConcurrentHashMap

/** Recalls with WeChat's own request, which also turns the message on this phone into a note once the server agrees. */
@CapabilityHandler(RecallMessage::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, MessageQueries.ByServerId::class, MessageQueries.NewRecall::class,
        MessageQueries.Queue::class, MessageQueries.Enqueue::class, MessageQueries.RequestEnd::class,
    ],
)
internal class RecallMessageHandler(private val hooks: HookService, private val host: HostServices, private val queries: QueryResults) :
    Handler<RecallMessage.Request, Unit>, Bootstrappable {
    private class Waiting(val ctx: HandlerContext, val reply: Reply<Unit>)

    internal var note: () -> String = ::recallNote

    /** By WeChat's request, which has no equality of its own. */
    private val waiting = ConcurrentHashMap<Any, Waiting>()

    override fun bootstrap() {
        hooks.before(queries.method(MessageQueries.RequestEnd)) {
            val call = args[3]?.let(waiting::remove) ?: return@before
            val kind = args[0] as Int
            val code = args[1] as Int
            if (kind == 0 && code == 0) call.reply.ok(Unit)
            else call.reply.hostRejected(if (code != 0) code else kind, "WeChat did not recall the message; it may be too old")
        }
    }

    override fun handle(ctx: HandlerContext, request: RecallMessage.Request, reply: Reply<Unit>) {
        if (host.uid() == null) return reply.notReady()
        val id = request.msgId.toLongOrNull()?.takeIf { it != 0L } ?: return reply.err(ErrorCode.INVALID_ARGUMENT, "That is no id of a message")
        val message = Members.invoke(queries.method(MessageQueries.ByServerId), null, request.peer.id, id)?.let(::StoredMessage)
        if (message == null || message.serverId != id || message.talker != request.peer.id) {
            return reply.err(ErrorCode.NOT_FOUND, "That conversation has no such message on this phone")
        }
        if (!message.canBeRecalled) return reply.err(ErrorCode.INVALID_ARGUMENT, "Only messages of the user's own can be recalled, and no payments")
        waiting.values.removeIf { it.ctx.isCanceled }
        val recall = queries.constructor(MessageQueries.NewRecall).apply { isAccessible = true }.newInstance(message.message, note(), "")
        waiting[recall] = Waiting(ctx, reply)
        val taken = try {
            Members.invoke(queries.method(MessageQueries.Enqueue), Members.invoke(queries.method(MessageQueries.Queue), null), recall) as Boolean
        } catch (t: Throwable) {
            waiting.remove(recall)
            throw t
        }
        if (!taken && waiting.remove(recall) != null) reply.hostRejected(0, "WeChat did not take the request")
    }
}
