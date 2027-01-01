package me.dartcv.nuke.capability.impl.message

import android.database.Cursor
import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.impl.hostDatabase
import me.dartcv.nuke.capability.impl.invalidPeer
import me.dartcv.nuke.capability.impl.isValid
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.message.ListMessages
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.host.service.splitSender
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.runtime.annotation.Requires

/** WeChat has the messages of all friends and groups in one table, with an index over the conversation and the time. */
@CapabilityHandler(ListMessages::class)
@Requires(
    queries = [
        AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class,
        AccountQueries.Select::class,
    ],
)
internal class ListMessagesHandler(private val host: HostServices, queries: QueryResults) : Handler<ListMessages.Request, ListMessages.Response> {
    private val database = hostDatabase(queries)

    override fun handle(ctx: HandlerContext, request: ListMessages.Request, reply: Reply<ListMessages.Response>) {
        val account = host.uid() ?: return reply.notReady()
        if (!request.peer.isValid) return reply.invalidPeer()
        val order = if (request.oldestFirst) "createTime, msgId" else "createTime desc, msgId desc"
        // The numbers are not from a text, so they may stand in the SQL.
        val sql = "select msgSvrId, type, isSend, createTime, content from message where talker = ? order by $order limit ${request.limit} offset ${request.offset}"
        reply.ok(ListMessages.Response(database.select(sql, request.peer.id) { it.message(request.peer, account) } ?: return reply.notReady()))
    }

    private fun Cursor.message(peer: Peer, account: String): ListMessages.Message {
        val type = getLong(1).toInt()
        val isOwn = getLong(2) == 1L
        val content = getString(4).orEmpty()
        val (sender, body) = when {
            StoredMessage.isNote(type) -> null to content
            isOwn -> account to content
            peer.type == PeerType.GROUP -> splitSender(content)
            else -> peer.id to content
        }
        val isText = (type == StoredMessage.TEXT || type == StoredMessage.NOTE) && body.isNotEmpty()
        return ListMessages.Message(
            msgId = getLong(0).takeIf { it != 0L }?.toString(), time = getLong(3) / 1000, isOwn, sender, if (isText) Element.Text(body) else Element.Other(type),
        )
    }
}
