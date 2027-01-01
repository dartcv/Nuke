package me.dartcv.nuke.feature.home

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.query.defs.PlusMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** More entries in the plus menu. */
@Feature(id = "home.plus_menu", category = Category.HOME, hotToggle = true)
@Requires(
    queries = [
        PlusMenuQueries.Tap::class, PlusMenuQueries.Show::class, PlusMenuQueries.Hide::class, PlusMenuQueries.OwnEntry::class, PlusMenuQueries.NewItem::class,
        ConversationListQueries.MainScreen::class, ConversationListQueries.OpenChat::class,
    ],
)
object MoreEntries : FeatureEntry {
    enum class Entry { SETTINGS, CHAT, STOP }

    val entries = enumSetOption(Entry.SETTINGS)

    override fun FeatureScope.install() {
        add(Entry.SETTINGS, R.string.option_home_plus_menu_entries_settings, "outlined_setting", ui::openSettings)
        add(Entry.CHAT, R.string.option_home_plus_menu_entries_chat, "filled_chats") { chooseChat() }
        add(Entry.STOP, R.string.option_home_plus_menu_entries_stop, "filled_close") { stopWeChat() }
    }

    private fun FeatureScope.add(entry: Entry, title: Int, icon: String, action: () -> Unit) =
        addToPlusMenu(title, icon, { if (entry in config[entries]) Strings.get(title) else null }, action)
}
