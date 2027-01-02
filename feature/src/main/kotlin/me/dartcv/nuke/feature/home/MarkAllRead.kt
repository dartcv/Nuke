package me.dartcv.nuke.feature.home

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.spec.conversation.MarkRead
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.common.confirm
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.PlusMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The plus menu marks all conversations as read. */
@Feature(id = "home.mark_all_read", category = Category.HOME, hotToggle = true)
@Requires(
    queries = [PlusMenuQueries.Tap::class, PlusMenuQueries.Show::class, PlusMenuQueries.Hide::class, PlusMenuQueries.OwnEntry::class, PlusMenuQueries.NewItem::class],
    capabilities = [MarkRead::class],
)
object MarkAllRead : FeatureEntry {
    override fun FeatureScope.install() = addToPlusMenu(R.string.feature_home_mark_all_read_title, "filled_done2") { markAllRead() }
}

/** Asks the user first. Needs [MarkRead]. */
internal fun FeatureScope.markAllRead() {
    confirm(Strings.get(R.string.feature_home_mark_all_read_title), Strings.get(R.string.home_mark_all_read_question)) {
        caps.newCall(MarkRead, MarkRead.Request()).enqueue {
            when (it) {
                is CapResult.Ok -> ui.toast(R.string.notice_mark_all_read_done, it.value.marked)
                is CapResult.Err -> ui.toast(R.string.notice_mark_all_read_failed)
            }
        }
    }
}
