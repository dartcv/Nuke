package me.dartcv.nuke.capability.impl.contact

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.HostRequests
import me.dartcv.nuke.capability.impl.conversation.storage
import me.dartcv.nuke.capability.impl.hostDatabase
import me.dartcv.nuke.capability.impl.invalidPeer
import me.dartcv.nuke.capability.impl.isValid
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.impl.protocol.SendLimiter
import me.dartcv.nuke.capability.impl.protocol.ask
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.contact.AcceptRequest
import me.dartcv.nuke.capability.spec.contact.CheckFriend
import me.dartcv.nuke.capability.spec.contact.DeleteFriend
import me.dartcv.nuke.capability.spec.contact.SetRemark
import me.dartcv.nuke.capability.spi.Bootstrappable
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.host.service.parseXml
import me.dartcv.nuke.protocol.codec.ProtoWriter
import me.dartcv.nuke.protocol.transport.CgiClient
import me.dartcv.nuke.protocol.transport.CgiRequest
import me.dartcv.nuke.protocol.transport.WeChatCgiClient
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.query.defs.ContactQueries
import me.dartcv.nuke.query.defs.ConversationQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.query.defs.ProtocolQueries
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.HookService
import java.util.concurrent.ConcurrentHashMap

/** Asks for what WeChat's page for a transfer shows of the one who is to get it. */
@CapabilityHandler(CheckFriend::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class,
        ProtocolQueries.RawRequest::class, ProtocolQueries.RawResponse::class, ProtocolQueries.MessageBytes::class,
        ProtocolQueries.BuildEnvelope::class, ProtocolQueries.Dispatch::class,
    ],
)
internal class CheckFriendHandler(private val host: HostServices, queries: QueryResults) : Handler<CheckFriend.Request, CheckFriend.Response> {
    private val contacts = ContactReader(hostDatabase(queries))

    /** Replaced in tests. */
    internal var client: CgiClient = WeChatCgiClient(queries)
    internal var limiter = SendLimiter(perCaller = 20, global = 20)

    override fun handle(ctx: HandlerContext, request: CheckFriend.Request, reply: Reply<CheckFriend.Response>) {
        if (!contacts.hasFriend(request.peer, host, reply)) return
        if (!limiter.tryAcquire(ctx.caller)) return reply.err(ErrorCode.RATE_LIMITED, "Too many questions within a minute", retryable = true)
        if (ctx.isCanceled) return reply.err(ErrorCode.CANCELLED, "The call ended before the request was sent")
        val body = ProtoWriter().string(WHO, request.peer.id).toByteArray()
        client.ask(CgiRequest("/cgi-bin/mmpay-bin/beforetransfer", 2783, body), reply) { answer ->
            // The name itself is the friend's real one in part, and nobody's business here.
            val isConfirmed = answer.bytes(NAME)?.isNotEmpty() == true
            CheckFriend.Response(isConfirmed, if (isConfirmed) null else answer.bytes(MESSAGE)?.decodeToString()?.ifBlank { null })
        }
    }

    private companion object {
        const val WHO = 2
        const val MESSAGE = 3
        const val NAME = 4
    }
}

/** Has the part of WeChat that the page about a friend uses delete them. It tells the server first and deletes here what the server has deleted. */
@CapabilityHandler(DeleteFriend::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class,
        ConversationQueries.Part::class, ContactQueries.Delete::class, ContactQueries.Deleted::class,
    ],
)
internal class DeleteFriendHandler(private val hooks: HookService, private val host: HostServices, private val queries: QueryResults) :
    Handler<DeleteFriend.Request, Unit>, Bootstrappable {
    private val contacts = ContactReader(hostDatabase(queries))

    /** By the friend's id. */
    private val waiting = ConcurrentHashMap<String, Reply<Unit>>()

    override fun bootstrap() {
        hooks.after(queries.method(ContactQueries.Deleted)) {
            val reply = waiting.remove(args[0]) ?: return@after
            val code = args[1] as Int
            if (code == 0) reply.ok(Unit) else reply.hostRejected(code, "WeChat did not delete the friend")
        }
    }

    override fun handle(ctx: HandlerContext, request: DeleteFriend.Request, reply: Reply<Unit>) {
        if (!contacts.hasFriend(request.peer, host, reply)) return
        val id = request.peer.id
        if (id.endsWith("@openim")) return reply.err(ErrorCode.INVALID_ARGUMENT, "WeChat deletes people of WeCom in another way")
        // Nothing of this can be taken back, so not for a caller that has given up.
        if (ctx.isCanceled) return reply.err(ErrorCode.CANCELLED, "The call ended before anything was deleted")
        val delete = queries.method(ContactQueries.Delete)
        // Its other interface is for the answer of the server; that of a part extends the one that all parts have.
        val part = delete.declaringClass.interfaces.single { it.interfaces.isNotEmpty() }
        val owner = checkNotNull(Members.invoke(queries.method(ConversationQueries.Part), null, part)) { "WeChat has no such part" }
        waiting[id] = reply
        try {
            Members.invoke(delete, owner, id, request.deleteHistory, false)
        } catch (t: Throwable) {
            waiting.remove(id)
            throw t
        }
    }
}

/**
 * Sends the request that WeChat's page sends. WeChat keeps what the other one wrote, with a ticket without which the server accepts
 * nobody. What else makes a friend, the server sends to all of the user's devices.
 */
@CapabilityHandler(AcceptRequest::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class,
        ContactQueries.NewAcceptance::class, MessageQueries.Queue::class, MessageQueries.Enqueue::class, MessageQueries.RequestEnd::class,
    ],
)
internal class AcceptRequestHandler(hooks: HookService, private val host: HostServices, private val queries: QueryResults) :
    Handler<AcceptRequest.Request, Unit>, Bootstrappable {
    private val database = hostDatabase(queries)
    private val contacts = ContactReader(database)
    private val requests = HostRequests(hooks, queries)

    override fun bootstrap() = requests.bootstrap()

    override fun handle(ctx: HandlerContext, request: AcceptRequest.Request, reply: Reply<Unit>) {
        val account = host.uid() ?: return reply.notReady()
        val peer = request.peer
        if (!peer.isValid || peer.type != PeerType.FRIEND) return reply.invalidPeer()
        if (contacts.knows(peer, account) ?: return reply.notReady()) return reply.ok(Unit)
        val asked = (database.select(ASKED, peer.id) { it.getString(0) } ?: return reply.notReady()).firstOrNull()?.let(::parseXml)
        val ticket = asked?.getAttribute("ticket")
        if (ticket.isNullOrEmpty()) return reply.err(ErrorCode.NOT_FOUND, "Nobody with that id has asked to be a friend")
        if (peer.id.endsWith("@openim")) return reply.err(ErrorCode.INVALID_ARGUMENT, "WeChat accepts people of WeCom in another way")
        if (ctx.isCanceled) return reply.err(ErrorCode.CANCELLED, "The call ended before anything was sent")
        val isSent = requests.send(ctx, reply, { reply.ok(Unit) }) {
            val acceptance = queries.constructor(ContactQueries.NewAcceptance).apply { isAccessible = true }
                .newInstance(ACCEPT, peer.id, ticket, asked.getAttribute("scene").toIntOrNull() ?: 0, asked.getAttribute("chatroomusername").ifEmpty { null }, 0, null, null)
            Members.invoke(queries.method(MessageQueries.Enqueue), Members.invoke(queries.method(MessageQueries.Queue), null), acceptance)
        }
        if (!isSent) reply.hostRejected(0, "WeChat did not take the request")
    }

    private companion object {
        const val ACCEPT = 3
        const val ASKED = "select msgContent from fmessage_msginfo where talker = ? and isSend = 0 and type = 1 order by createTime desc limit 1"
    }
}

@CapabilityHandler(SetRemark::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class,
        ConversationQueries.Part::class, ConversationQueries.Contacts::class, ConversationQueries.Contact::class, ContactQueries.SetRemark::class,
    ],
)
internal class SetRemarkHandler(private val host: HostServices, private val queries: QueryResults) : Handler<SetRemark.Request, Unit> {
    private val contacts = ContactReader(hostDatabase(queries))

    override fun handle(ctx: HandlerContext, request: SetRemark.Request, reply: Reply<Unit>) {
        if (!contacts.hasFriend(request.peer, host, reply)) return
        val friend = Members.invoke(queries.method(ConversationQueries.Contact), queries.storage(ConversationQueries.Contacts), request.peer.id, true)
        Members.invoke(queries.method(ContactQueries.SetRemark), null, friend, request.name)
        reply.ok(Unit)
    }
}

/** Answers [reply] itself when the user has no such friend. */
private fun ContactReader.hasFriend(peer: Peer, host: HostServices, reply: Reply<*>): Boolean {
    val account = host.uid()
    if (account == null) {
        reply.notReady()
    } else if (!peer.isValid || peer.type != PeerType.FRIEND) {
        reply.invalidPeer()
    } else when (knows(peer, account)) {
        null -> reply.notReady()
        false -> reply.err(ErrorCode.NOT_FOUND, "The user has no such friend")
        true -> return true
    }
    return false
}
