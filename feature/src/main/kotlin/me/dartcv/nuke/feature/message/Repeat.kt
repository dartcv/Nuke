package me.dartcv.nuke.feature.message

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.spec.message.ForwardMessage
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The menu of a message sends the same once more into the same chat. */
@Feature(id = "message.repeat", category = Category.MESSAGE, hotToggle = true)
@Requires(
    queries = [MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class],
    capabilities = [ForwardMessage::class],
)
object Repeat : FeatureEntry {
    override fun FeatureScope.install() = addToMessageMenu(
        R.string.menu_repeat, "refresh",
        // One that is still being sent has no id yet by which it could be found.
        fits = { (it.canBeForwarded || it.type == StoredMessage.VOICE) && it.serverId != 0L && Conversations.peerOf(it.talker) != null },
    ) { message ->
        val peer = Conversations.peerOf(message.talker) ?: return@addToMessageMenu
        caps.newCall(ForwardMessage, ForwardMessage.Request(peer, message.serverId.toString(), peer)).enqueue {
            if (it is CapResult.Err) ui.toast(R.string.notice_repeat_failed)
        }
    }
}
