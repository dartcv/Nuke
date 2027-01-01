package me.dartcv.nuke.feature.chat

import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.util.WeakHashMap

/** Messages that one person sends in a row stand closer together, with the avatar and the name only beside the first. */
@Feature(id = "chat.merge_rows", category = Category.CHAT, hotToggle = true)
@Requires(
    queries = [
        ChatScreenQueries.BindRow::class, ChatScreenQueries.RowMessage::class, ChatScreenQueries.RowAdapter::class,
        ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class,
    ],
)
object MergeRows : FeatureEntry {
    /** Half of the space between two messages, and all that WeChat leaves empty at the top of a row. */
    private const val SPACE_DP = 6f

    internal fun continues(message: StoredMessage, above: StoredMessage?): Boolean =
        above != null && !message.isNote && !above.isNote && message.isOwn == above.isOwn && message.sender == above.sender

    override fun FeatureScope.install() = installWith { it.context.dp(SPACE_DP).toInt() }

    /** For tests, whose views have no context. */
    internal fun FeatureScope.installWith(space: (View) -> Int) {
        val adapter = queries.field(ChatScreenQueries.RowAdapter)
        val moved = WeakHashMap<View, Int>()
        fun putBack(row: View) = moved.remove(row)?.let { row.setPadding(row.paddingLeft, it, row.paddingRight, row.paddingBottom) }
        watchRows { row ->
            putBack(row.view)
            // WeChat writes the time above a message after a pause, which ends what belongs together.
            if (row.time?.visibility == View.VISIBLE || !continues(row.message, row.messageAbove(adapter))) return@watchRows
            // It shows both again itself with the next message in this row.
            row.avatarFrame?.let { if (it.visibility == View.VISIBLE) it.visibility = View.INVISIBLE }
            row.name?.visibility = View.GONE
            val view = row.view
            moved[view] = view.paddingTop
            view.setPadding(view.paddingLeft, view.paddingTop - space(view), view.paddingRight, view.paddingBottom)
        }
        onCloseUi { for (row in moved.keys.toList()) putBack(row) }
    }
}
