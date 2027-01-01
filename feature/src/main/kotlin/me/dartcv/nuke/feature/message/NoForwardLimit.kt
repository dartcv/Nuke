package me.dartcv.nuke.feature.message

import android.app.Activity
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.forceResult
import me.dartcv.nuke.query.defs.MessageLimitQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** A message can be forwarded to more than nine chats at once. */
@Feature(id = "message.no_forward_limit", category = Category.MESSAGE, hotToggle = true)
@Requires(queries = [MessageLimitQueries.ContactPage::class, MessageLimitQueries.IsFull::class])
object NoForwardLimit : FeatureEntry {
    private const val LIMIT = "max_limit_num"

    /** The limit that only forwarding has; the page also asks for the members of groups and the like. */
    private const val WECHATS = 9

    override fun FeatureScope.install() {
        before(MessageLimitQueries.ContactPage) {
            val intent = (receiver as Activity).intent ?: return@before
            if (intent.getIntExtra(LIMIT, 0) == WECHATS) intent.putExtra(LIMIT, Int.MAX_VALUE)
        }
        forceResult(MessageLimitQueries.IsFull, value = false)
    }
}
