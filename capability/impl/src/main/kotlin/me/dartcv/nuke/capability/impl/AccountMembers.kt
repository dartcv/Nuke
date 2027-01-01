package me.dartcv.nuke.capability.impl

import me.dartcv.nuke.generated.query.GeneratedQueries
import me.dartcv.nuke.host.service.AccountMembers
import me.dartcv.nuke.host.service.HostDatabase
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.QueryStore
import me.dartcv.nuke.query.defs.AccountQueries

private val NEEDED = listOf(AccountQueries.IsReady, AccountQueries.LoginInfo, AccountQueries.Storages, AccountQueries.Database, AccountQueries.Select)
private val IDS = GeneratedQueries.nodes.filter { it.query in NEEDED }.map { it.id }

/**
 * What the host services read the account with. They serve the whole module and not one capability, so no annotation can declare
 * these queries for them. Null while one of them has no result, as before the first scan.
 */
fun accountMembers(store: QueryStore): AccountMembers? {
    val results = store.snapshot().resultsFor("system.account", IDS)
    if (!NEEDED.all(results::isAvailable)) return null
    return AccountMembers(results.method(AccountQueries.IsReady), results.method(AccountQueries.LoginInfo), hostDatabase(results))
}

internal fun hostDatabase(queries: QueryResults): HostDatabase =
    HostDatabase(queries.method(AccountQueries.Storages), queries.field(AccountQueries.Database), queries.method(AccountQueries.Select))
