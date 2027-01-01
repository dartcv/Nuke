package me.dartcv.nuke.feature.contacts

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.common.friendsNow
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.InfoPageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The page of a member of a group says who brought them in, which WeChat shows to the owner alone. */
@Feature(id = "contacts.show_inviter", category = Category.CONTACTS, hotToggle = true)
@Requires(
    queries = [
        InfoPageQueries.PersonPage::class, InfoPageQueries.GroupPage::class, InfoPageQueries.NewRow::class, InfoPageQueries.SetKey::class,
        InfoPageQueries.Refresh::class, InfoPageQueries.Insert::class, InfoPageQueries.Tapped::class,
    ],
    capabilities = [ListGroupMembers::class, ListFriends::class],
)
object ShowInviter : FeatureEntry {
    override fun FeatureScope.install() =
        addToInfoPage(R.string.contact_row_inviter, value = { if (it.isMember) Strings.get(R.string.contact_inviter_ask) else null }) { row ->
            background {
                val answer = inviterOf(row.page.id, checkNotNull(row.page.group))
                post { row.show(answer) }
            }
        }

    private fun FeatureScope.inviterOf(member: String, group: String): String {
        val members = (caps.newCall(ListGroupMembers, ListGroupMembers.Request(group)).execute() as? CapResult.Ok)?.value?.members
            ?: return Strings.get(R.string.contact_inviter_failed)
        val inviter = members.find { it.id == member }?.inviter ?: return Strings.get(R.string.contact_inviter_unknown)
        // The inviter may have left the group. The user's own name for somebody says the most.
        return (friendsNow() as? CapResult.Ok)?.value?.find { it.peer.id == inviter }?.name
            ?: members.find { it.id == inviter }?.let { it.nickname ?: it.name } ?: inviter
    }
}
