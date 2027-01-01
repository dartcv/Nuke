package me.dartcv.nuke.capability.impl.message

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.spec.message.AddNote
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Requires

/** Stores a note as WeChat does when it tells who joined a group. Such a note does not count as unread. */
@CapabilityHandler(AddNote::class)
@Requires(queries = [AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, MessageQueries.NewNote::class])
internal class AddNoteHandler(private val host: HostServices, queries: QueryResults) : Handler<AddNote.Request, Unit> {
    private val newNote = queries.method(MessageQueries.NewNote)

    override fun handle(ctx: HandlerContext, request: AddNote.Request, reply: Reply<Unit>) {
        if (host.uid() == null) return reply.notReady()
        if (Conversations.peerOf(request.peer.id) != request.peer) return reply.err(ErrorCode.INVALID_ARGUMENT, "The peer is no friend or group of that type")
        // WeChat puts the names of people in the place of each %s, and here there are none.
        val text = request.text.replace("%s", "% s")
        Members.invoke(newNote, null, request.peer.id, null, text, false, "", LOCAL)
        reply.ok(Unit)
    }

    private companion object {
        /** In the column isSend: neither received nor sent. */
        const val LOCAL = 2
    }
}
