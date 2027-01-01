package me.dartcv.nuke.feature.chat

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.forceResult
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Two taps on an avatar in a chat no longer pat anybody. */
@Feature(id = "chat.no_pat", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatScreenQueries.PatAvatar::class])
object NoPat : FeatureEntry {
    override fun FeatureScope.install() {
        // As when WeChat refuses it itself: the avatar does not shake either.
        forceResult(ChatScreenQueries.PatAvatar, value = true)
    }
}
