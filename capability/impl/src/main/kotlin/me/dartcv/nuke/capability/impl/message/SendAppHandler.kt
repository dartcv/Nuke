package me.dartcv.nuke.capability.impl.message

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.contact.ContactReader
import me.dartcv.nuke.capability.impl.hostDatabase
import me.dartcv.nuke.capability.impl.invalidPeer
import me.dartcv.nuke.capability.impl.isValid
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.spec.message.SendApp
import me.dartcv.nuke.capability.spi.Bootstrappable
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.hook.Outcome

/**
 * Stores and sends an app message from the caller's XML, using WeChat's own parser and storage. A newer part of WeChat takes some kinds of
 * them, such as quotes. It tells no id then, and stores the message a little later on a thread of its own, so the handler looks out for that.
 */
@CapabilityHandler(SendApp::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class,
        AccountQueries.Select::class, MessageQueries.ParseApp::class, MessageQueries.SendApp::class, MessageQueries.Insert::class,
        MessageQueries.Update::class, MessageQueries.RequestEnd::class,
    ],
)
internal class SendAppHandler(private val hooks: HookService, private val host: HostServices, private val queries: QueryResults) :
    Handler<SendApp.Request, SendApp.Response>, Bootstrappable {
    private val contacts = ContactReader(hostDatabase(queries))

    private class Sending(val ctx: HandlerContext, val reply: Reply<SendApp.Response>, val to: String) {
        val caller: Thread = Thread.currentThread()

        /** Whether the newer part of WeChat has it. */
        @Volatile var isTaken = false
    }

    /** What WeChat has yet to store, in the order of sending. */
    private val unstored = ConcurrentLinkedQueue<Sending>()

    /** By the id of the message on this phone. */
    private val sending = ConcurrentHashMap<Long, Sending>()

    /** What this thread of WeChat has just marked as failed. It tells why right after that, unless the message was taken. */
    private val refused = ThreadLocal<List<Sending>>()

    override fun bootstrap() {
        hooks.after(queries.method(MessageQueries.Insert)) {
            // WeChat stores messages all the time, and hardly any of them is waited for.
            if (unstored.isEmpty()) return@after
            val id = (outcome as? Outcome.Returned)?.value as? Long ?: return@after
            stored(id, StoredMessage(args[0] ?: return@after))
        }
        hooks.before(queries.method(MessageQueries.Update)) {
            val id = args[0] as Long
            if (sending.containsKey(id)) updated(id, StoredMessage(checkNotNull(args[1])))
        }
        hooks.before(queries.method(MessageQueries.RequestEnd)) {
            val failed = refused.get() ?: return@before
            refused.remove()
            val code = args[1] as Int
            for (message in failed) message.reply.hostRejected(code, "WeChat did not send the message")
        }
    }

    private fun stored(id: Long, message: StoredMessage) {
        if (!message.isOwn || !message.isApp) return
        val current = Thread.currentThread()
        val here = unstored.filter { it.to == message.talker }
        val waiting = here.firstOrNull { it.caller === current } ?: here.firstOrNull() ?: return
        if (!unstored.remove(waiting)) return
        if (waiting.caller !== current) waiting.isTaken = true
        if (id > 0) sending[id] = waiting
        // Otherwise the call that sends it tells so.
        else if (waiting.isTaken) waiting.reply.hostRejected(0, "WeChat did not store the message")
    }

    private fun updated(id: Long, message: StoredMessage) {
        val status = message.status
        if (status != SENT && status != FAILED) return
        val waiting = sending.remove(id) ?: return
        when {
            status == SENT -> waiting.reply.ok(SendApp.Response(message.serverId.takeIf { it != 0L }?.toString()))
            waiting.isTaken -> waiting.reply.hostRejected(0, "WeChat did not send the message")
            else -> refused.set(refused.get().orEmpty() + waiting)
        }
    }

    override fun handle(ctx: HandlerContext, request: SendApp.Request, reply: Reply<SendApp.Response>) {
        val account = host.uid() ?: return reply.notReady()
        if (!request.peer.isValid) return reply.invalidPeer()
        if (!(contacts.knows(request.peer, account) ?: return reply.notReady())) return reply.err(ErrorCode.NOT_FOUND, "The user has no such friend or group")
        if (ctx.isCanceled) return reply.err(ErrorCode.CANCELLED, "The call ended before the message was sent")
        if (host.uid() != account) return reply.notReady()
        val app = Members.invoke(queries.method(MessageQueries.ParseApp), null, request.xml) ?: return reply.err(ErrorCode.INVALID_ARGUMENT, "WeChat did not read the XML")
        unstored.removeIf { it.ctx.isCanceled }
        sending.values.removeIf { it.ctx.isCanceled }
        // WeChat may have stored it, and even sent it, before the call returns.
        val message = Sending(ctx, reply, request.peer.id).also(unstored::add)
        val result = try {
            checkNotNull(Members.invoke(queries.method(MessageQueries.SendApp), null, app, "", "", request.peer.id, "", null)) { "WeChat returned nothing" }
        } catch (t: Throwable) {
            forget(message)
            throw t
        }
        val code = Members.fieldOrNull(result, "first") as Int
        val id = Members.fieldOrNull(result, "second") as Long?
        when {
            code != 0 || id != null && id <= 0 -> {
                forget(message)
                reply.hostRejected(code, "WeChat did not store the message")
            }
            id == null -> message.isTaken = true
            unstored.remove(message) -> sending[id] = message
        }
    }

    private fun forget(message: Sending) {
        unstored.remove(message)
        sending.values.remove(message)
    }

    private companion object {
        const val SENT = 2
        const val FAILED = 5
    }
}
