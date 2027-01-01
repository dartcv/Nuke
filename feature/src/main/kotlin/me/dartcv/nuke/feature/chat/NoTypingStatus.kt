package me.dartcv.nuke.feature.chat

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.skip
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Does not tell the other side that the user is typing. */
@Feature(id = "chat.no_typing_status", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatInputQueries.SendTyping::class])
object NoTypingStatus : FeatureEntry {
    override fun FeatureScope.install() {
        skip(ChatInputQueries.SendTyping)
    }
}
