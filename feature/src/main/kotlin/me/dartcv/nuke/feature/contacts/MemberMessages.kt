package me.dartcv.nuke.feature.contacts

import android.content.Intent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.InfoPageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The page of a member of a group leads to what they wrote there, on the page that WeChat has for the search by member. */
@Feature(id = "contacts.member_messages", category = Category.CONTACTS, hotToggle = true)
@Requires(
    queries = [
        InfoPageQueries.PersonPage::class, InfoPageQueries.GroupPage::class, InfoPageQueries.NewRow::class, InfoPageQueries.SetKey::class,
        InfoPageQueries.Refresh::class, InfoPageQueries.Insert::class, InfoPageQueries.Tapped::class,
        InfoPageQueries.MemberMessages::class,
    ],
)
object MemberMessages : FeatureEntry {
    override fun FeatureScope.install() = addToInfoPage(R.string.contact_row_messages, value = { if (it.isMember) "" else null }) { row ->
        val page = row.page
        page.activity.startActivity(
            Intent(page.activity, queries.clazz(InfoPageQueries.MemberMessages)).apply {
                putExtra("RoomInfo_Id", page.group)
                putExtra("room_member", page.id)
                putExtra("title", Strings.get(R.string.contact_row_messages))
            },
        )
    }
}
