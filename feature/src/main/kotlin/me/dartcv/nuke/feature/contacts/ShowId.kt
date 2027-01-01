package me.dartcv.nuke.feature.contacts

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.common.copyText
import me.dartcv.nuke.feature.common.dateText
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.InfoPageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The page about a person or a group shows the id by which WeChat knows them, and since when somebody is a friend. */
@Feature(id = "contacts.show_id", category = Category.CONTACTS, hotToggle = true)
@Requires(
    queries = [
        InfoPageQueries.PersonPage::class, InfoPageQueries.GroupPage::class, InfoPageQueries.NewRow::class, InfoPageQueries.SetKey::class,
        InfoPageQueries.Refresh::class, InfoPageQueries.Insert::class, InfoPageQueries.Tapped::class,
    ],
)
object ShowId : FeatureEntry {
    val since = boolOption(default = true)

    override fun FeatureScope.install() {
        val person = queries.clazz(InfoPageQueries.PersonPage).contactField()
        fun friendSince(page: InfoPage): String? {
            if (page.isGroup) return null
            // In seconds; 0 for who is no friend.
            val seconds = person.get(page.activity)?.let { Members.fieldOrNull(it, "field_createTime") } as Long? ?: return null
            return if (seconds > 0) dateText(seconds * 1000) else null
        }
        // What is added last stands first.
        addToInfoPage(R.string.contact_row_since, value = { if (config[since]) friendSince(it) else null }) { row -> friendSince(row.page)?.let { copy(row.page, it) } }
        addToInfoPage(R.string.contact_row_id, value = { it.id }) { copy(it.page, it.page.id) }
    }

    private fun FeatureScope.copy(page: InfoPage, text: String) {
        if (page.activity.copyText(text)) ui.toast(R.string.web_copied)
    }
}
