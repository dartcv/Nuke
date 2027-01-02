package me.dartcv.nuke.capability.impl.message

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.contact.ContactReader
import me.dartcv.nuke.capability.impl.hostDatabase
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.message.ForwardMessage
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Has WeChat forward a message as from its own list of selected messages. Voices it only forwards to what the user has connected, by
 * sending a copy, and that works for everybody.
 */
@CapabilityHandler(ForwardMessage::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class,
        MessageQueries.ByServerId::class, MessageQueries.Forward::class, MessageQueries.Application::class,
    ],
)
@Optional(queries = [MessageQueries.CopyVoice::class, MessageQueries.NewVoiceUpload::class, MessageQueries.Queue::class, MessageQueries.Enqueue::class])
internal class ForwardMessageHandler(private val host: HostServices, private val queries: QueryResults) : Handler<ForwardMessage.Request, Unit> {
    private val contacts = ContactReader(hostDatabase(queries))

    /** Replaced in tests. */
    internal var onMain = MAIN_THREAD

    override fun handle(ctx: HandlerContext, request: ForwardMessage.Request, reply: Reply<Unit>) {
        val account = host.uid() ?: return reply.notReady()
        if (Conversations.peerOf(request.to.id) != request.to) return reply.err(ErrorCode.INVALID_ARGUMENT, "The target is no friend or group of that type")
        if (!(contacts.knows(request.to, account) ?: return reply.notReady())) return reply.err(ErrorCode.NOT_FOUND, "The user has no such friend or group")
        val id = request.msgId.toLongOrNull()?.takeIf { it != 0L } ?: return reply.err(ErrorCode.INVALID_ARGUMENT, "That is no id of a message")
        val message = Members.invoke(queries.method(MessageQueries.ByServerId), null, request.from.id, id)?.let(::StoredMessage)
        // WeChat may find it in another conversation, which the caller may have no access to.
        if (message == null || message.serverId != id || message.talker != request.from.id) return reply.err(ErrorCode.NOT_FOUND, "That conversation has no such message on this phone")
        val isVoice = message.type == StoredMessage.VOICE
        if (!isVoice && !message.canBeForwarded) return reply.err(ErrorCode.INVALID_ARGUMENT, "WeChat does not forward messages of type ${message.type}")
        if (ctx.isCanceled) return reply.err(ErrorCode.CANCELLED, "The call ended before the message was sent")
        if (host.uid() != account) return reply.notReady()
        if (isVoice) return sendVoice(message, request.to, reply)
        val context = Members.invoke(queries.method(MessageQueries.Application), null)
        Members.invoke(queries.method(MessageQueries.Forward), null, context, request.to.id, message.message, message.isInGroup, false, "")
        reply.ok(Unit)
    }

    private fun sendVoice(message: StoredMessage, to: Peer, reply: Reply<Unit>) {
        if (!VOICE_QUERIES.all(queries::isAvailable)) return reply.err(ErrorCode.UNAVAILABLE, "This version of WeChat does not let voices be sent")
        val length = message.voice?.lengthMs ?: 0
        if (length == 0 || message.mediaPath.isEmpty()) return reply.err(ErrorCode.NOT_FOUND, "WeChat has not loaded the voice yet")
        val copy = Members.invoke(queries.method(MessageQueries.CopyVoice), null, to.id, message.mediaPath, length) as String?
            ?: return reply.err(ErrorCode.NOT_FOUND, "WeChat no longer has the file of the voice")
        onMain { queries.uploadVoice(copy, reply, Unit) }
    }

    private companion object {
        val VOICE_QUERIES = listOf(MessageQueries.CopyVoice, MessageQueries.NewVoiceUpload, MessageQueries.Queue, MessageQueries.Enqueue)
    }
}
