package me.dartcv.nuke.feature.home

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerNumbersOption
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.feature.api.peerNumbersOption
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The order of the pinned conversations, and whether WeChat may fold them up. */
@Feature(id = "home.pinned", category = Category.HOME, hotToggle = true)
@Requires(
    queries = [
        ConversationListQueries.MainScreen::class, ConversationListQueries.ClassicView::class, ConversationListQueries.RecyclerView::class,
        ConversationListQueries.EntryId::class, ConversationListQueries.BindRow::class, ConversationListQueries.Reload::class,
        ConversationListQueries.CompareEntries::class, ConversationListQueries.EnoughToFold::class,
    ],
)
object Pinned : FeatureEntry {
    val order = peerNumbersOption(range = 0..10, groups = true, maxItems = 200, official = true)
    val neverFold = boolOption(default = false)

    override fun FeatureScope.install() {
        val conversationOf = listedConversations()
        fun orderOf(conversation: ListedConversation) = config[order].let { it[conversation.id] ?: it[PeerNumbersOption.EVERY] } ?: 0
        mapResult<Int>(ConversationListQueries.CompareEntries) { result ->
            val one = conversationOf(receiver ?: return@mapResult result)
            val other = conversationOf(args[0] ?: return@mapResult result)
            // WeChat puts those of the later time first, and the pinned ones before all others.
            val compared = orderOf(other).compareTo(orderOf(one))
            if (compared != 0 && one.isPinned && other.isPinned) compared else result
        }
        for (enough in queries.methods(ConversationListQueries.EnoughToFold)) mapResult<Boolean>(enough) { it && !config[neverFold] }
        onCloseUi { reloadConversations() }
        config.onChange { reloadConversations() }
        post { reloadConversations() }
    }
}
