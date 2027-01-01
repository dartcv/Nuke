package me.dartcv.nuke.feature.message

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.message.ForwardMessage
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerChoice
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The menu of a voice forwards it, which WeChat does with nearly everything else. */
@Feature(id = "message.forward_any", category = Category.MESSAGE, hotToggle = true)
@Requires(
    queries = [MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class],
    capabilities = [ForwardMessage::class],
)
object ForwardAny : FeatureEntry {
    /** As many as WeChat forwards to at once. */
    private const val MOST = 9
    private const val PAUSE_MS = 600L

    override fun FeatureScope.install() = addToMessageMenu(
        R.string.menu_forward_voice, "share",
        fits = { it.type == StoredMessage.VOICE && it.serverId != 0L && Conversations.peerOf(it.talker) != null },
    ) { message ->
        val from = Conversations.peerOf(message.talker) ?: return@addToMessageMenu
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.menu_forward_voice),
                text = Strings.get(R.string.feature_message_forward_any_question),
                peers = PeerChoice(limit = MOST),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.menu_forward_voice), isMain = true) {
                        forward(from, message.serverId.toString(), peers.mapNotNull(Conversations::peerOf))
                    },
                ),
            )
        }
    }

    /** One after the other. Stops at the first that fails, since the others would for the same reason. */
    private fun FeatureScope.forward(from: Peer, id: String, to: List<Peer>) {
        caps.newCall(ForwardMessage, ForwardMessage.Request(from, id, to.firstOrNull() ?: return)).enqueue { result ->
            when {
                result is CapResult.Err -> ui.toast(R.string.notice_repeat_failed)
                to.size == 1 -> ui.toast(R.string.feature_message_forward_any_done)
                else -> post(PAUSE_MS) { forward(from, id, to.drop(1)) }
            }
        }
    }
}
