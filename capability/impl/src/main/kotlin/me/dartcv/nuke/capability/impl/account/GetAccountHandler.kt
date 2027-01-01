package me.dartcv.nuke.capability.impl.account

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.runtime.annotation.Requires

/** The queries are those of the host services, which cannot say themselves that they are missing. */
@CapabilityHandler(GetAccount::class)
@Requires(queries = [AccountQueries.IsReady::class, AccountQueries.LoginInfo::class, AccountQueries.Storages::class, AccountQueries.Database::class, AccountQueries.Select::class])
internal class GetAccountHandler(private val host: HostServices) : Handler<Unit, GetAccount.Response> {
    override fun handle(ctx: HandlerContext, request: Unit, reply: Reply<GetAccount.Response>) {
        val account = host.account() ?: return reply.notReady()
        reply.ok(GetAccount.Response(account.uid, account.nickname))
    }
}
