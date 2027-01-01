package me.dartcv.nuke.capability.impl.group

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.impl.contact.ContactReader
import me.dartcv.nuke.capability.impl.hostDatabase
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.impl.page
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.runtime.annotation.Requires

@CapabilityHandler(ListGroups::class)
@Requires(queries = [AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class])
internal class ListGroupsHandler(private val host: HostServices, queries: QueryResults) : Handler<ListGroups.Request, ListGroups.Response> {
    private val contacts = ContactReader(hostDatabase(queries))

    override fun handle(ctx: HandlerContext, request: ListGroups.Request, reply: Reply<ListGroups.Response>) {
        val account = host.uid() ?: return reply.notReady()
        val groups = (contacts.groups(account) ?: return reply.notReady()).filter { it.name.contains(request.name, ignoreCase = true) }
        reply.ok(ListGroups.Response(groups.page(request.offset, request.limit), groups.size))
    }
}
