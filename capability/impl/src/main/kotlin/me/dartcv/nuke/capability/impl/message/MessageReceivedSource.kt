package me.dartcv.nuke.capability.impl.message

import me.dartcv.nuke.capability.EventSource
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.MessageReceived
import me.dartcv.nuke.capability.spi.Bootstrappable
import me.dartcv.nuke.capability.spi.EventSink
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.hook.Outcome

/**
 * New messages from others. WeChat stores each of them once, on the thread that talks to the server; what it already has it updates
 * instead. The same method also stores the user's own messages and notes that nobody wrote.
 */
@EventSource(MessageReceived::class)
@Requires(queries = [MessageQueries.Insert::class])
internal class MessageReceivedSource(
    private val hooks: HookService,
    private val queries: QueryResults,
    private val sink: EventSink<MessageReceived.Payload>,
) : Bootstrappable {
    internal var now: () -> Long = System::currentTimeMillis

    override fun bootstrap() {
        hooks.after(queries.method(MessageQueries.Insert)) {
            // Without an id WeChat could not store the message, and the user does not see it either.
            val id = (outcome as? Outcome.Returned)?.value as? Long ?: 0
            if (id > 0) args[0]?.let { received(StoredMessage(it)) }
        }
    }

    private fun received(message: StoredMessage) {
        // Only what came from the server has its id.
        if (message.isOwn || message.serverId == 0L || message.isNote || now() - message.createTime > NEWS_MS) return
        val peer = Conversations.peerOf(message.talker) ?: return
        val sender = if (peer.type == PeerType.GROUP) message.sender ?: return else peer.id
        val content = message.body
        val element = if (message.type == StoredMessage.TEXT && content.isNotEmpty()) Element.Text(content) else Element.Other(message.type)
        sink.emit(MessageReceived.Payload(peer, sender, message.serverId.toString(), message.createTime / 1000, element))
    }

    private companion object {
        const val NEWS_MS = 10 * 60_000L
    }
}
