package me.dartcv.nuke.capability.impl.contact

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.impl.hostDatabase
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.impl.page
import me.dartcv.nuke.capability.spec.contact.ListOfficial
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.runtime.annotation.Requires

@CapabilityHandler(ListOfficial::class)
@Requires(queries = [AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class])
internal class ListOfficialHandler(private val host: HostServices, queries: QueryResults) : Handler<ListOfficial.Request, ListOfficial.Response> {
    private val contacts = ContactReader(hostDatabase(queries))

    override fun handle(ctx: HandlerContext, request: ListOfficial.Request, reply: Reply<ListOfficial.Response>) {
        if (host.uid() == null) return reply.notReady()
        val accounts = contacts.officialAccounts() ?: return reply.notReady()
        reply.ok(ListOfficial.Response(accounts.page(request.offset, request.limit), accounts.size))
    }
}
