package me.dartcv.nuke.feature.message

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.message.ListMessages
import me.dartcv.nuke.capability.spec.message.RecallMessage
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The menu of a message that the user has just sent recalls it together with all that the user sent into the chat after it. */
@Feature(id = "message.batch_recall", category = Category.MESSAGE, hotToggle = true)
@Requires(
    queries = [MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class],
    capabilities = [ListMessages::class, RecallMessage::class],
)
object BatchRecall : FeatureEntry {
    /** As fast as somebody could do it by hand. */
    private const val PAUSE_MS = 600L
    private const val MOST = 200

    override fun FeatureScope.install() = addToMessageMenu(
        R.string.menu_recall_from_here, "undo", fits = { it.isRecent() && Conversations.peerOf(it.talker) != null },
    ) { message ->
        val peer = Conversations.peerOf(message.talker) ?: return@addToMessageMenu
        val since = message.createTime / 1000
        caps.newCall(ListMessages, ListMessages.Request(peer, limit = MOST)).enqueue { result ->
            if (result !is CapResult.Ok) return@enqueue ui.toast(R.string.notice_recall_failed)
            // The oldest first, since its time runs out first.
            val ids = result.value.messages.filter { it.isOwn && it.time >= since }.mapNotNull { it.msgId }.reversed()
            post { ask(peer, ids) }
        }
    }

    private fun FeatureScope.ask(peer: Peer, ids: List<String>) {
        if (ids.isEmpty()) return ui.toast(R.string.notice_recall_failed)
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.feature_message_batch_recall_title),
                text = Strings.get(R.string.feature_message_batch_recall_question, ids.size),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.feature_message_batch_recall_start), isMain = true) { recall(peer, ids, 0, 0) },
                ),
            )
        }
    }

    private fun FeatureScope.recall(peer: Peer, ids: List<String>, at: Int, failed: Int) {
        if (at == ids.size) {
            return if (failed == 0) ui.toast(R.string.feature_message_batch_recall_done, ids.size)
            else ui.toast(R.string.feature_message_batch_recall_partly, ids.size - failed, failed)
        }
        caps.newCall(RecallMessage, RecallMessage.Request(peer, ids[at])).enqueue { result ->
            post(PAUSE_MS) { recall(peer, ids, at + 1, if (result is CapResult.Err) failed + 1 else failed) }
        }
    }
}
