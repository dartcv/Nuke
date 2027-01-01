package me.dartcv.nuke.capability.impl.group

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.hostDatabase
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.protocol.codec.ProtoMessage
import me.dartcv.nuke.protocol.codec.ProtoValue
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.runtime.annotation.Requires

/** WeChat keeps the members of a group as one protobuf message in its row, which its server sends with the group. */
@CapabilityHandler(ListGroupMembers::class)
@Requires(queries = [AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class])
internal class ListGroupMembersHandler(queries: QueryResults) : Handler<ListGroupMembers.Request, ListGroupMembers.Response> {
    private val database = hostDatabase(queries)

    override fun handle(ctx: HandlerContext, request: ListGroupMembers.Request, reply: Reply<ListGroupMembers.Response>) {
        val groups = database.select("select roomowner, roomdata from chatroom where chatroomname = ?", request.group) { row ->
            ListGroupMembers.Response(row.getString(0)?.ifEmpty { null }, membersOf(row.getBlob(1)))
        } ?: return reply.notReady()
        val group = groups.firstOrNull() ?: return reply.err(ErrorCode.NOT_FOUND, "WeChat has no such group")
        reply.ok(group.copy(members = named(group.members)))
    }

    private fun membersOf(data: ByteArray?): List<ListGroupMembers.Member> =
        ProtoMessage.parse(data ?: ByteArray(0)).all(MEMBERS).filterIsInstance<ProtoValue.Bytes>().map { ProtoMessage.parse(it.value) }.mapNotNull { member ->
            val id = member.bytes(ID)?.decodeToString() ?: return@mapNotNull null
            ListGroupMembers.Member(
                id, member.bytes(NICKNAME)?.decodeToString()?.ifEmpty { null }, (member.long(FLAGS) ?: 0) and ADMIN != 0L,
                inviter = member.bytes(INVITER)?.decodeToString()?.ifEmpty { null },
            )
        }

    private fun named(members: List<ListGroupMembers.Member>): List<ListGroupMembers.Member> {
        // SQLite takes no more than 999 arguments.
        val names = members.map { it.id }.chunked(500).flatMap { ids ->
            database.select("select username, nickname from rcontact where username in (${ids.joinToString { "?" }})", *ids.toTypedArray()) { row ->
                row.getString(0) to row.getString(1)?.ifBlank { null }
            }.orEmpty()
        }.toMap()
        return members.map { it.copy(name = names[it.id]) }
    }

    private companion object {
        const val MEMBERS = 1
        const val ID = 1
        const val NICKNAME = 2
        const val FLAGS = 3
        const val INVITER = 4
        const val ADMIN = 2048L
    }
}
