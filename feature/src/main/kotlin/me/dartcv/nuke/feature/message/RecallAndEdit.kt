package me.dartcv.nuke.feature.message

import android.view.View
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.spec.message.RecallMessage
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.chat.openChatIn
import me.dartcv.nuke.feature.common.shown
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The menu of a text that the user has just sent recalls it and puts it back into the input field. */
@Feature(id = "message.recall_and_edit", category = Category.MESSAGE, hotToggle = true)
@Requires(
    queries = [
        MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class,
        ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class, ChatInputQueries.Editor::class, ChatInputQueries.SetText::class,
    ],
    capabilities = [RecallMessage::class],
)
object RecallAndEdit : FeatureEntry {
    override fun FeatureScope.install() = installWith { ui.activity?.window?.decorView }

    /** For tests, which have no windows. */
    internal fun FeatureScope.installWith(screen: () -> View?) = addToMessageMenu(
        R.string.menu_recall_edit, "pencil",
        fits = { it.type == StoredMessage.TEXT && it.isRecent() && Conversations.peerOf(it.talker) != null },
    ) { message ->
        val peer = Conversations.peerOf(message.talker) ?: return@addToMessageMenu
        // The recall changes the message itself.
        val text = message.content
        caps.newCall(RecallMessage, RecallMessage.Request(peer, message.serverId.toString())).enqueue { result ->
            if (result is CapResult.Err) return@enqueue ui.toast(R.string.notice_recall_failed)
            post {
                val views = screen() ?: return@post
                // In another chat the text has no business. WeChat's note about the recall offers it as well.
                if (openChatIn(views)?.peer == peer.id) write(views, text)
            }
        }
    }

    private fun FeatureScope.write(screen: View, text: String) {
        val setText = queries.method(ChatInputQueries.SetText)
        val bar = screen.shown(setText.declaringClass) ?: return
        val started = Members.invoke(queries.method(ChatInputQueries.Editor), bar)?.let { Members.call(it, "getText") }?.toString().orEmpty()
        Members.invoke(setText, bar, if (started.isBlank()) text else "$started\n$text")
    }
}

/** WeChat's server allows recalling for two minutes. */
internal fun StoredMessage.isRecent(now: Long = System.currentTimeMillis()): Boolean = canBeRecalled && now - createTime < RECALL_MS

private const val RECALL_MS = 2 * 60_000L
