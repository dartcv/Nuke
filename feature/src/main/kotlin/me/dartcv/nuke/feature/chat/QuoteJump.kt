package me.dartcv.nuke.feature.chat

import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** A tap on a quote goes to the quoted message in the chat, where WeChat shows it on a page of its own. */
@Feature(id = "chat.quote_jump", category = Category.CHAT, hotToggle = true)
@Requires(
    queries = [ChatScreenQueries.OpenQuoted::class, ChatScreenQueries.QuotedMessage::class, ChatScreenQueries.GoToQuoted::class, ChatScreenQueries.Talker::class],
)
object QuoteJump : FeatureEntry {
    val messages = boolOption(default = true)
    val bar = boolOption(default = true)

    override fun FeatureScope.install() {
        val talkerOf = queries.method(ChatScreenQueries.Talker)
        val find = queries.method(ChatScreenQueries.QuotedMessage)
        val go = queries.method(ChatScreenQueries.GoToQuoted)
        // Where the tap came from, for WeChat's statistics; the last one says nothing about it.
        val source = go.parameterTypes.last().enumConstants?.lastOrNull()
        before(ChatScreenQueries.OpenQuoted) {
            val (chat, view, id, talker, quote) = listOf(args[0], args[2], args[3], args[4], args[5])
            if (!config[if (args[1] == null) bar else messages]) return@before
            val peer = Members.invoke(talkerOf, chat) as String
            val quoted = Members.invoke(find, null, Conversations.isGroup(peer), peer, id, talker, quote, "")
            // A message that is gone can still be read in the quote, which is what WeChat's page shows.
            if (quoted == null || StoredMessage(quoted).id == 0L) return@before
            Members.invoke(go, null, chat, null, null, view, id, talker, quote, source)
            returnEarly(null)
        }
    }
}
