package me.dartcv.nuke.capability.impl.message

import java.util.concurrent.ConcurrentHashMap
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

/** Stores and sends an app message from the caller's XML, using WeChat's own parser and storage. */
@CapabilityHandler(SendApp::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class,
        AccountQueries.Select::class, MessageQueries.ParseApp::class, MessageQueries.SendApp::class, MessageQueries.Update::class,
        MessageQueries.RequestEnd::class,
    ],
)
internal class SendAppHandler(private val hooks: HookService, private val host: HostServices, private val queries: QueryResults) :
    Handler<SendApp.Request, SendApp.Response>, Bootstrappable {
    private val contacts = ContactReader(hostDatabase(queries))

    private class Sending(val reply: Reply<SendApp.Response>)

    private val sending = ConcurrentHashMap<Long, Sending>()
    private val refused = ThreadLocal<List<Sending>>()

    override fun bootstrap() {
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

    private fun updated(id: Long, message: StoredMessage) {
        val status = message.status
        if (status != SENT && status != FAILED) return
        val waiting = sending.remove(id) ?: return
        if (status == FAILED) refused.set(refused.get().orEmpty() + waiting)
        else waiting.reply.ok(SendApp.Response(message.serverId.takeIf { it != 0L }?.toString()))
    }

    override fun handle(ctx: HandlerContext, request: SendApp.Request, reply: Reply<SendApp.Response>) {
        val account = host.uid() ?: return reply.notReady()
        if (!request.peer.isValid) return reply.invalidPeer()
        if (!(contacts.knows(request.peer, account) ?: return reply.notReady())) return reply.err(ErrorCode.NOT_FOUND, "The user has no such friend or group")
        if (ctx.isCanceled) return reply.err(ErrorCode.CANCELLED, "The call ended before the message was sent")
        if (host.uid() != account) return reply.notReady()
        val app = Members.invoke(queries.method(MessageQueries.ParseApp), null, request.xml) ?: return reply.err(ErrorCode.INVALID_ARGUMENT, "WeChat did not read the XML")
        val result = Members.invoke(queries.method(MessageQueries.SendApp), null, app, "", "", request.peer.id, "", null) ?: return reply.fail(IllegalStateException("WeChat returned nothing"))
        val code = Members.fieldOrNull(result, "first") as Int
        val id = Members.fieldOrNull(result, "second") as Long?
        if (code != 0 || id == null || id <= 0) return reply.hostRejected(code, "WeChat did not store the message")
        val message = Sending(reply)
        sending[id] = message
    }

    private companion object {
        const val SENT = 2
        const val FAILED = 5
    }
}
