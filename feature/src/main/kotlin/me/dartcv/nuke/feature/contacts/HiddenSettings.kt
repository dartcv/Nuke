package me.dartcv.nuke.feature.contacts

import android.content.Context
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.query.defs.InfoPageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The settings for a person have the rows that WeChat leaves out for some, such as those who are not friends. */
@Feature(id = "contacts.hidden_settings", category = Category.CONTACTS, hotToggle = true)
@Requires(queries = [InfoPageQueries.Refresh::class, InfoPageQueries.SettingsPage::class])
object HiddenSettings : FeatureEntry {
    /** The others are for official accounts and bots, and mean nothing for a person. */
    internal val SHOWN = setOf(
        "setting_remark", "setting_permission", "setting_send_card", "setting_shortcut", "setting_star", "setting_blacklist", "setting_report", "setting_delete",
    )

    override fun FeatureScope.install() {
        val page = queries.clazz(InfoPageQueries.SettingsPage)
        val list = queries.method(InfoPageQueries.Refresh).declaringClass
        val context = list.instanceFields { it == Context::class.java }.single()
        // The keys of the rows that are not shown.
        val hidden = list.instanceFields { it == HashSet::class.java }.single()
        before(InfoPageQueries.Refresh) {
            if (page.isInstance(context.get(receiver))) (hidden.get(receiver) as HashSet<*>).removeAll(SHOWN)
        }
    }
}
