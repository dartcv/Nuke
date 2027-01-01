package me.dartcv.nuke.capability.impl.contact

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.impl.hostDatabase
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.impl.page
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.runtime.annotation.Requires

@CapabilityHandler(ListFriends::class)
@Requires(queries = [AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class])
internal class ListFriendsHandler(private val host: HostServices, queries: QueryResults) : Handler<ListFriends.Request, ListFriends.Response> {
    private val contacts = ContactReader(hostDatabase(queries))

    override fun handle(ctx: HandlerContext, request: ListFriends.Request, reply: Reply<ListFriends.Response>) {
        val account = host.uid() ?: return reply.notReady()
        val friends = (contacts.friends(account) ?: return reply.notReady())
            .filter { it.name.contains(request.name, ignoreCase = true) || it.nickname.contains(request.name, ignoreCase = true) }
        reply.ok(ListFriends.Response(friends.page(request.offset, request.limit), friends.size))
    }
}
