package me.dartcv.nuke.feature.home

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.query.defs.PlusMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** An entry in the plus menu empties the list of conversations and fills it again. */
@Feature(id = "home.hide_all", category = Category.HOME, hotToggle = true)
@Requires(
    queries = [
        PlusMenuQueries.Tap::class, PlusMenuQueries.Show::class, PlusMenuQueries.Hide::class, PlusMenuQueries.OwnEntry::class, PlusMenuQueries.NewItem::class,
        ConversationListQueries.MainScreen::class, ConversationListQueries.ClassicView::class, ConversationListQueries.RecyclerView::class,
        ConversationListQueries.LoadPage::class, ConversationListQueries.Belongs::class, ConversationListQueries.EntryId::class,
        ConversationListQueries.BindRow::class, ConversationListQueries.Reload::class, ConversationListQueries.TotalUnread::class,
        ConversationListQueries.UpdateUnread::class,
    ],
)
object HideAll : FeatureEntry {
    override fun FeatureScope.install() {
        // They stay hidden when WeChat starts again.
        val mark = File(folder, "hidden")
        val isHidden = AtomicBoolean(mark.exists())
        hideConversations { isHidden.get() }
        addToPlusMenu(
            R.string.feature_home_hide_all_title, "filled_eyes_off",
            { Strings.get(if (isHidden.get()) R.string.home_show_all else R.string.feature_home_hide_all_title) },
        ) {
            isHidden.set(!isHidden.get())
            background { if (isHidden.get()) mark.createNewFile() else mark.delete() }
            refreshHidden()
        }
    }
}
