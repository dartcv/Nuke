package me.dartcv.nuke.capability.impl.conversation

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.contact.ContactReader
import me.dartcv.nuke.capability.impl.hostDatabase
import me.dartcv.nuke.capability.impl.invalidPeer
import me.dartcv.nuke.capability.impl.isValid
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.impl.page
import me.dartcv.nuke.capability.model.Conversation
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.conversation.DeleteHistory
import me.dartcv.nuke.capability.spec.conversation.HideConversation
import me.dartcv.nuke.capability.spec.conversation.ListConversations
import me.dartcv.nuke.capability.spec.conversation.MarkRead
import me.dartcv.nuke.capability.spec.conversation.MuteConversation
import me.dartcv.nuke.capability.spec.conversation.PinConversation
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.reflect.HostProxy
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.SingleMethodQuery
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.query.defs.ConversationQueries
import me.dartcv.nuke.runtime.annotation.Requires
import org.json.JSONObject

@CapabilityHandler(ListConversations::class)
@Requires(queries = [AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class])
internal class ListConversationsHandler(private val host: HostServices, queries: QueryResults) : Handler<ListConversations.Request, ListConversations.Response> {
    private val conversations = ConversationReader(hostDatabase(queries))

    override fun handle(ctx: HandlerContext, request: ListConversations.Request, reply: Reply<ListConversations.Response>) {
        host.uid() ?: return reply.notReady()
        val peer = request.peer
        if (peer?.isValid == false) return reply.invalidPeer()
        val found = ((if (peer == null) conversations.all() else conversations.find(peer.id)) ?: return reply.notReady())
            .filter { it.name.contains(request.name, ignoreCase = true) }
        reply.ok(ListConversations.Response(found.page(request.offset, request.limit), found.size))
    }
}

@CapabilityHandler(MarkRead::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class,
        ConversationQueries.MarkRead::class, ConversationQueries.Storage::class, ConversationQueries.Part::class, ConversationQueries.Tell::class,
    ],
)
internal class MarkReadHandler(private val host: HostServices, private val queries: QueryResults) : Handler<MarkRead.Request, MarkRead.Response> {
    private val conversations = ConversationReader(hostDatabase(queries))

    override fun handle(ctx: HandlerContext, request: MarkRead.Request, reply: Reply<MarkRead.Response>) {
        host.uid() ?: return reply.notReady()
        val peer = request.peer
        if (peer?.isValid == false) return reply.invalidPeer()
        val unread = (conversations.unread() ?: return reply.notReady()).filter { peer == null || it == peer.id }
        val storage = queries.storage(ConversationQueries.Storage)
        for (id in unread) Members.invoke(queries.method(ConversationQueries.MarkRead), storage, id)
        reply.ok(MarkRead.Response(unread.size))
        // Each is a request to the server, and the user need not wait for them.
        unread.forEachIndexed { index, id ->
            if (index > 0) Thread.sleep(PAUSE_MS)
            queries.tell(id, READ)
        }
    }

    private companion object {
        const val PAUSE_MS = 100L
    }
}

@CapabilityHandler(MuteConversation::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class,
        ConversationQueries.MuteFriend::class, ConversationQueries.UnmuteFriend::class, ConversationQueries.Contact::class, ConversationQueries.Contacts::class,
        ConversationQueries.Part::class, ConversationQueries.GroupNotifications::class, ConversationQueries.Answer::class,
    ],
)
internal class MuteConversationHandler(private val host: HostServices, private val queries: QueryResults) : Handler<MuteConversation.Request, Unit> {
    private val contacts = ContactReader(hostDatabase(queries))

    override fun handle(ctx: HandlerContext, request: MuteConversation.Request, reply: Reply<Unit>) {
        val account = host.uid() ?: return reply.notReady()
        if (!request.peer.isValid) return reply.invalidPeer()
        // Without a conversation too: the setting is that of the friend or the group.
        if (!(contacts.knows(request.peer, account) ?: return reply.notReady())) return reply.err(ErrorCode.NOT_FOUND, "The user has no such friend or group")
        if (request.peer.type == PeerType.GROUP) return muteGroup(request.peer.id, request.muted, reply)
        val friend = Members.invoke(queries.method(ConversationQueries.Contact), queries.storage(ConversationQueries.Contacts), request.peer.id, true)
        Members.invoke(queries.method(if (request.muted) ConversationQueries.MuteFriend else ConversationQueries.UnmuteFriend), null, friend, true)
        reply.ok(Unit)
    }

    private fun muteGroup(id: String, muted: Boolean, reply: Reply<Unit>) {
        val change = queries.method(ConversationQueries.GroupNotifications)
        val answer = HostProxy.create(queries.method(ConversationQueries.Answer).declaringClass) { _, arguments ->
            val result = arguments[0] as JSONObject
            if (result.optBoolean("success")) reply.ok(Unit) else reply.hostRejected(0, "WeChat did not change the group")
            null
        }
        // It keeps nothing, and is an object of its own class only because it is a function.
        val owner = change.declaringClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        Members.invoke(change, owner, JSONObject().put("group_id", id).put("notification_enabled", !muted), answer)
    }
}

@CapabilityHandler(PinConversation::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class,
        ConversationQueries.Pin::class, ConversationQueries.Unpin::class,
    ],
)
internal class PinConversationHandler(private val host: HostServices, private val queries: QueryResults) : Handler<PinConversation.Request, Unit> {
    private val conversations = ConversationReader(hostDatabase(queries))

    override fun handle(ctx: HandlerContext, request: PinConversation.Request, reply: Reply<Unit>) {
        val conversation = conversations.ofPeer(request.peer, host, reply) ?: return
        if (conversation.isPinned != request.pinned) {
            Members.invoke(queries.method(if (request.pinned) ConversationQueries.Pin else ConversationQueries.Unpin), null, conversation.peer.id, true, true)
        }
        reply.ok(Unit)
    }
}

@CapabilityHandler(HideConversation::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class,
        ConversationQueries.Hide::class, ConversationQueries.Tell::class,
    ],
)
internal class HideConversationHandler(private val host: HostServices, private val queries: QueryResults) : Handler<HideConversation.Request, Unit> {
    private val conversations = ConversationReader(hostDatabase(queries))

    override fun handle(ctx: HandlerContext, request: HideConversation.Request, reply: Reply<Unit>) {
        val id = (conversations.ofPeer(request.peer, host, reply) ?: return).peer.id
        Members.invoke(queries.method(ConversationQueries.Hide), null, id)
        queries.tell(id, HIDDEN)
        reply.ok(Unit)
    }
}

@CapabilityHandler(DeleteHistory::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class,
        ConversationQueries.DeleteMessages::class, ConversationQueries.Drop::class, ConversationQueries.Tell::class, ConversationQueries.Unpin::class,
    ],
)
internal class DeleteHistoryHandler(private val host: HostServices, private val queries: QueryResults) : Handler<DeleteHistory.Request, Unit> {
    private val conversations = ConversationReader(hostDatabase(queries))

    override fun handle(ctx: HandlerContext, request: DeleteHistory.Request, reply: Reply<Unit>) {
        val conversation = conversations.ofPeer(request.peer, host, reply) ?: return
        val id = conversation.peer.id
        // Nothing of this can be taken back, so not for a caller that has given up.
        if (ctx.isCanceled) return reply.err(ErrorCode.CANCELLED, "The call ended before anything was deleted")
        // WeChat tells with the last message, which must still be there.
        queries.tell(id, DELETED)
        if (conversation.isPinned) Members.invoke(queries.method(ConversationQueries.Unpin), null, id, true, true)
        val delete = queries.method(ConversationQueries.DeleteMessages)
        val progress = HostProxy.create(delete.parameterTypes[1]) { method, _ ->
            // WeChat asks whether the user has stopped it, and tells when it is done.
            if (method.returnType == Boolean::class.javaPrimitiveType) return@create false
            try {
                Members.invoke(queries.method(ConversationQueries.Drop), null, id)
                reply.ok(Unit)
            } catch (e: RuntimeException) {
                reply.fail(e)
            }
            null
        }
        Members.invoke(delete, null, listOf(id), progress)
    }
}

/** What WeChat's server is told, and through it the other devices. */
private const val READ = 1
private const val HIDDEN = 14
private const val DELETED = 15

private fun QueryResults.tell(id: String, what: Int) = Members.invoke(method(ConversationQueries.Tell), null, id, what)

/** The storage that [query] gives, from the part of WeChat that has it. The kernel knows a part by the one interface of its class. */
internal fun QueryResults.storage(query: SingleMethodQuery): Any {
    val giver = method(query)
    val part = checkNotNull(Members.invoke(method(ConversationQueries.Part), null, giver.declaringClass.interfaces.single())) { "WeChat has no such part" }
    return checkNotNull(Members.invoke(giver, part)) { "WeChat has no such storage" }
}

/** Answers [reply] itself where there is no such conversation. */
private fun ConversationReader.ofPeer(peer: Peer, host: HostServices, reply: Reply<*>): Conversation? {
    if (host.uid() == null) {
        reply.notReady()
    } else if (!peer.isValid) {
        reply.invalidPeer()
    } else {
        val found = find(peer.id)
        if (found == null) reply.notReady()
        else if (found.isEmpty()) reply.err(ErrorCode.NOT_FOUND, "The user has no such conversation")
        else return found.single()
    }
    return null
}
