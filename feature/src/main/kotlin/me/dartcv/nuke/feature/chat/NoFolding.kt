package me.dartcv.nuke.feature.chat

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.skip
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Shows the whole text of messages that WeChat folds after two lines. */
@Feature(id = "chat.no_folding", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatScreenQueries.FoldText::class])
object NoFolding : FeatureEntry {
    override fun FeatureScope.install() {
        skip(ChatScreenQueries.FoldText)
    }
}
