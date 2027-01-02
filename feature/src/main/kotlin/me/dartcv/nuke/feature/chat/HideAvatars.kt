package me.dartcv.nuke.feature.chat

import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Shows messages without the avatars beside them. */
@Feature(id = "chat.hide_avatars", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatScreenQueries.BindRow::class, ChatScreenQueries.RowMessage::class, ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class])
object HideAvatars : FeatureEntry {
    val own = boolOption(default = true)
    val friends = boolOption(default = true)
    val groups = boolOption()

    override fun FeatureScope.install() = watchRows(LAYOUT_PRIORITY) { row ->
        val hides = if (row.message.isOwn) own else if (row.message.isInGroup) groups else friends
        // WeChat shows it again itself with the next message in this row.
        if (config[hides]) row.avatarFrame?.visibility = View.GONE
    }
}
