package me.dartcv.nuke.feature.chat

import android.view.View
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.TextInput
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.feature.common.shown
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.arg
import me.dartcv.nuke.runtime.hook.opt
import java.util.Collections
import java.util.WeakHashMap

/** What WeChat writes for a mention: the space after the name is its own, which nobody types. */
internal fun mentionOf(name: String) = "@$name\u2005"

/**
 * Shows another name in the mentions of the user's own texts: in the next one, after holding the send button, or in all of them. The
 * name changes when WeChat stores the message, which then has the ids of the members already, so the same people are told.
 */
@Feature(id = "chat.mention_name", category = Category.CHAT)
@Requires(
    queries = [
        ChatInputQueries.NameButton::class, ChatInputQueries.Editor::class, ChatInputQueries.QuotedId::class,
        ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class, MessageQueries.Insert::class,
    ],
)
object MentionName : FeatureEntry {
    private const val MAX_NAME = 32
    private val mention = Regex("@[^@\u2005]+\u2005")

    /** For every mention; empty for none. */
    val fixed = stringOption(maxLength = MAX_NAME)

    /** The chat whose next message gets the name, and the name. */
    @Volatile
    private var next: Pair<String, String>? = null

    override fun FeatureScope.install() {
        onClose { next = null }
        before(MessageQueries.Insert) {
            val message = StoredMessage(args.opt(0) ?: return@before)
            if (!message.isOwn || !message.isInGroup) return@before
            val chosen = next?.takeIf { it.first == message.talker }?.also { next = null }?.second
            val name = chosen ?: nameIn(config[fixed])
            if (message.type != StoredMessage.TEXT || name.isEmpty()) return@before
            val text = message.content
            val changed = mention.replace(text) { mentionOf(name) }
            if (changed != text) Members.set(message.message, "field_content", changed)
        }
        val sendButtons = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
        after(ChatInputQueries.NameButton) { if (args[1] == ChatButton.SEND.id) sendButtons += arg<View>(0) }
        onHoldWritten(R.string.menu_mention_name) { activity, peer ->
            if (!Conversations.isGroup(peer.id)) return@onHoldWritten ui.toast(R.string.feature_chat_mention_group_only)
            val editor = queries.method(ChatInputQueries.Editor)
            val bar = activity.window.decorView.shown(editor.declaringClass) ?: return@onHoldWritten
            // WeChat sends a text that quotes something as an app message, whose text is part of an XML.
            if (Members.invoke(queries.method(ChatInputQueries.QuotedId), bar) != 0L) return@onHoldWritten ui.toast(R.string.feature_chat_mention_name_quote)
            val text = Members.invoke(editor, bar)?.let { Members.call(it, "getText") }?.toString().orEmpty()
            ask(peer, text) { bar.tree().firstOrNull { it in sendButtons }?.performClick() == true }
        }
    }

    /** Asks for the name in the mentions of [text]; [send] has WeChat send it and tells whether it could. */
    internal fun FeatureScope.ask(peer: Peer, text: String, send: () -> Boolean) {
        if (!mention.containsMatchIn(text)) return ui.toast(R.string.feature_chat_mention_name_none)
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.menu_mention_name),
                text = Strings.get(R.string.feature_chat_mention_name_ask),
                input = TextInput(Strings.get(R.string.option_chat_mention_name_fixed_title), config[fixed], MAX_NAME),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.web_confirm), isMain = true) {
                        val name = nameIn(typed)
                        if (name.isEmpty()) return@DialogButton ui.toast(R.string.feature_chat_mention_name_empty)
                        next = peer.id to name
                        if (!send()) {
                            next = null
                            ui.toast(R.string.notice_repeat_failed)
                        }
                    },
                ),
            )
        }
    }

    /** Without an @ of its own: WeChat expects one for each member. */
    private fun nameIn(typed: String) = typed.replace("@", "").trim()
}
