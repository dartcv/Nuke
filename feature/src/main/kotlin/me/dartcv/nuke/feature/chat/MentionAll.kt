package me.dartcv.nuke.feature.chat

import me.dartcv.nuke.runtime.hook.opt
import android.view.View
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.accountNow
import me.dartcv.nuke.feature.common.shown
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.query.defs.MentionQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Holding the send button in a group lets the user choose many members to mention at once. The message goes out as WeChat makes it
 * itself: the ids in its source, and a name for each of them in the text, without which nobody was told of the mention.
 * All members go there by id too: WeChat offers `notify@all` only to the owner and the admins of a group.
 */
@Feature(id = "chat.mention_members", category = Category.CHAT)
@Requires(
    queries = [
        ChatInputQueries.NameButton::class, ChatInputQueries.Editor::class, ChatInputQueries.SetText::class,
        ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class, MessageQueries.Insert::class,
        MentionQueries.MergeMsgSourceNode::class,
    ],
    capabilities = [GetAccount::class, ListGroupMembers::class, SendMessage::class],
)
object MentionAll : FeatureEntry {
    /** WeChat's server keeps the first 200 ids of an at-user list. */
    private const val MAX_AT_USERS = 200

    /** The space that WeChat writes after the name in a mention. */
    private const val AFTER_NAME = '\u2005'

    @Volatile
    private var pending: Pair<String, String>? = null

    override fun FeatureScope.install() {
        onClose { pending = null }
        before(MessageQueries.Insert) {
            val info = args.opt(0) ?: return@before
            val message = runCatching { StoredMessage(info) }.getOrNull() ?: return@before
            if (!message.isOwn || message.type != StoredMessage.TEXT) return@before
            val chosen = pending ?: return@before
            pending = null
            if (message.talker != chosen.first) return@before
            Members.invoke(queries.method(MentionQueries.MergeMsgSourceNode), null, info, "<atuserlist><![CDATA[${chosen.second}]]></atuserlist>", false)
        }
        onHoldWritten(R.string.menu_mention_members) { activity, peer ->
            if (!Conversations.isGroup(peer.id)) return@onHoldWritten ui.toast(R.string.feature_chat_mention_group_only)
            val editor = queries.method(ChatInputQueries.Editor)
            val bar = activity.window.decorView.shown(editor.declaringClass) ?: return@onHoldWritten
            val text = written(bar)
            if (text.isBlank()) return@onHoldWritten ui.toast(R.string.feature_chat_mention_empty)
            background {
                val group = caps.newCall(ListGroupMembers, ListGroupMembers.Request(peer.id)).execute()
                val members = (group as? CapResult.Ok)?.value?.members.orEmpty().filter { it.id != accountNow() }
                post {
                    if (members.isEmpty()) return@post ui.toast(R.string.feature_chat_mention_no_members)
                    choose(peer, text, members) {
                        if (bar.isShown && written(bar) == text) Members.invoke(queries.method(ChatInputQueries.SetText), bar, "")
                    }
                }
            }
        }
    }

    /** Asks which of [members] to mention and sends [text] with their ids; [onSent] runs on the main thread. */
    internal fun FeatureScope.choose(peer: Peer, text: String, members: List<ListGroupMembers.Member>, onSent: () -> Unit) {
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.menu_mention_members),
                text = Strings.get(R.string.feature_chat_mention_choose, MAX_AT_USERS),
                items = members.map { "${nameOf(it)} (${it.id})" },
                limit = minOf(MAX_AT_USERS, members.size),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.web_confirm), isMain = true) { chosen ->
                        val told = chosen.take(MAX_AT_USERS).map { members[it] }.filter { it.id != "weixin" && it.id != "filehelper" }
                        if (told.isEmpty()) return@DialogButton ui.toast(R.string.notice_pick_member)
                        pending = peer.id to told.joinToString(",") { it.id }
                        val mentions = told.joinToString("") { "@${nameOf(it)}$AFTER_NAME" }
                        caps.newCall(SendMessage, SendMessage.Request(peer, Element.Text(mentions + text))).enqueue { result ->
                            if (result is CapResult.Ok) {
                                post { onSent() }
                            } else {
                                pending = null
                                ui.toast(R.string.notice_repeat_failed)
                            }
                        }
                    },
                ),
            )
        }
    }

    /** What everybody in the group may see: never the user's own remark. */
    private fun nameOf(member: ListGroupMembers.Member): String =
        member.nickname?.takeIf(String::isNotBlank) ?: member.name?.takeIf(String::isNotBlank) ?: member.id

    private fun FeatureScope.written(bar: View): String =
        (Members.invoke(queries.method(ChatInputQueries.Editor), bar)?.let { Members.call(it, "getText") } ?: "").toString()
}
