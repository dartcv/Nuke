package me.dartcv.nuke.feature.message

import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.peerListOption
import me.dartcv.nuke.feature.common.ServerMessages
import me.dartcv.nuke.feature.common.isListed
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Takes off a message the mark that it calls everybody in the group. WeChat then treats it as any other message: in a muted group it
 * says nothing. While WeChat sleeps, the process that waits for news tells of messages itself, so that one is changed there too.
 */
@Feature(id = "message.no_at_all_alert", category = Category.MESSAGE, process = [ProcessKind.MAIN, ProcessKind.OTHER], hotToggle = true)
@Requires(queries = [MessageQueries.Receive::class, MessageQueries.Received::class, MessageQueries.LightPush::class])
object NoAtAllAlert : FeatureEntry {
    /** All groups when it is empty. */
    val only = peerListOption()
    val except = peerListOption()

    private const val EVERYBODY = "notify@all"

    override fun FeatureScope.install() {
        val message = queries.field(MessageQueries.Received)
        val messages = ServerMessages(message.type)
        fun calm(received: Any) {
            val source = messages.source(received)
            if (EVERYBODY !in source) return
            val group = messages.from(received)
            if (!Conversations.isGroup(group) || !isListed(group, only, except)) return
            // It stands in a list with commas, in which WeChat passes over what is empty.
            messages.setSource(received, source.replace(EVERYBODY, ""))
        }
        before(MessageQueries.Receive) { message.get(args[0])?.let(::calm) }
        before(MessageQueries.LightPush) { args[args.size - 1]?.let(::calm) }
    }
}
