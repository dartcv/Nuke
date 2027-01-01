package me.dartcv.nuke.feature.chat

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.message.SendApp
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerChoice
import me.dartcv.nuke.feature.api.TextInput
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.feature.common.allFriends
import me.dartcv.nuke.feature.common.copyText
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random

/** A row of a chat record that the user puts together. */
internal data class ForgedMessage(
    val senderId: String,
    val senderName: String,
    val senderHeadUrl: String,
    val text: String,
    val timeMillis: Long,
)

/**
 * Builds a chat-record message from chosen rows and sends it through WeChat's app message path. Receivers see the rows as
 * an ordinary forwarded record; it is not a record of the chat with them.
 */
@Feature(id = "chat.fabricate_history", category = Category.CHAT)
@Requires(capabilities = [ListFriends::class, SendApp::class])
object FabricateHistory : FeatureEntry {
    val title = stringOption(maxLength = 200)
    val description = stringOption(maxLength = 500)
    val compose = actionOption()

    private class Composing(val target: Peer, val friends: List<Friend>) {
        val rows = ArrayList<ForgedMessage>()
    }

    override fun FeatureScope.install() = onTap(compose) {
        if (!isAvailable(ListFriends) || !isAvailable(SendApp)) return@onTap ui.toast(R.string.notice_card_incomplete)
        allFriends { result ->
            val friends = (result as? CapResult.Ok)?.value.orEmpty().filter { it.peer.id != "weixin" && it.peer.id != "filehelper" }
            if (friends.isEmpty()) return@allFriends ui.toast(R.string.notice_forge_no_friends)
            chooseTarget(friends)
        }
    }

    private fun FeatureScope.chooseTarget(friends: List<Friend>) {
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.feature_chat_fabricate_history_title),
                text = Strings.get(R.string.feature_chat_fabricate_history_target),
                peers = PeerChoice(groups = true, limit = 1),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.web_confirm), isMain = true) {
                        val id = peers.firstOrNull() ?: return@DialogButton ui.toast(R.string.notice_pick_peer)
                        val target = Conversations.peerOf(id) ?: return@DialogButton ui.toast(R.string.notice_pick_peer)
                        askSender(Composing(target, friends))
                    },
                ),
            )
        }
    }

    private fun FeatureScope.askSender(state: Composing) {
        val names = state.friends.map { it.name }
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.feature_chat_fabricate_history_sender),
                items = names,
                limit = 1,
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.web_confirm), isMain = true) { chosen ->
                        val index = chosen.firstOrNull() ?: return@DialogButton ui.toast(R.string.notice_pick_member)
                        val friend = state.friends[index]
                        askText(state, friend)
                    },
                ),
            )
        }
    }

    private fun FeatureScope.askText(state: Composing, friend: Friend) {
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.feature_chat_fabricate_history_message),
                text = friend.name,
                input = TextInput(maxLength = 2_000, lines = 4),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.web_cancel)),
                    DialogButton(Strings.get(R.string.feature_chat_fabricate_history_add), isMain = true) {
                        val text = typed.trim()
                        if (text.isEmpty()) return@DialogButton ui.toast(R.string.notice_forge_empty_text)
                        state.rows += ForgedMessage(friend.peer.id, friend.nickname.ifEmpty { friend.name }, friend.avatarUrl.orEmpty(), text, System.currentTimeMillis())
                        askMore(state)
                    },
                ),
            )
        }
    }

    private fun FeatureScope.askMore(state: Composing) {
        val summary = state.rows.take(5).joinToString("\n") { "${it.senderName}: ${it.text}" } +
            if (state.rows.size > 5) "\n..." else ""
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.feature_chat_fabricate_history_title),
                text = summary,
                buttons = listOf(
                    DialogButton(Strings.get(R.string.feature_chat_fabricate_history_more)) { askSender(state) },
                    DialogButton(Strings.get(R.string.feature_chat_fabricate_history_copy)) { copyXml(state) },
                    DialogButton(Strings.get(R.string.feature_chat_fabricate_history_send), isMain = true) { send(state) },
                ),
            )
        }
    }

    private fun FeatureScope.xmlOf(state: Composing): String {
        val rowsSummary = state.rows.take(5).joinToString("\n") { "${it.senderName}: ${it.text}" } + if (state.rows.size > 5) "\n..." else ""
        val outerTitle = config[title].trim().ifEmpty { Strings.get(R.string.feature_chat_fabricate_history_default_title) }
        val outerDesc = config[description].trim().ifEmpty { rowsSummary }
        return forgedHistoryXml(outerTitle, outerDesc, state.rows)
    }

    private fun FeatureScope.copyXml(state: Composing) {
        val xml = xmlOf(state)
        val activity = ui.activity
        if (activity != null && activity.copyText(xml)) ui.toast(R.string.feature_chat_fabricate_history_copied)
        else ui.toast(R.string.web_copy_failed)
    }

    private fun FeatureScope.send(state: Composing) {
        val xml = xmlOf(state)
        caps.newCall(SendApp, SendApp.Request(state.target, xml)).enqueue { result ->
            if (result is CapResult.Ok) ui.toast(R.string.feature_chat_fabricate_history_sent) else ui.toast(R.string.notice_repeat_failed)
        }
    }
}

private fun xmlEscape(text: String): String = buildString(text.length) {
    for (ch in text) when (ch) {
        '&' -> append("&amp;")
        '<' -> append("&lt;")
        '>' -> append("&gt;")
        '"' -> append("&quot;")
        '\'' -> append("&apos;")
        else -> append(ch)
    }
}

private fun xmlEscapeNewLines(text: String): String = xmlEscape(text).replace("\n", "&#x0A;").replace(" ", "&#x20;")

/** Builds the type-19 record message that WeChat opens as a chat history. */
internal fun forgedHistoryXml(outerTitle: String, outerDesc: String, rows: List<ForgedMessage>): String {
    val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    val base = System.currentTimeMillis()
    return buildString {
        appendLine("<msg>")
        appendLine("    <appmsg>")
        appendLine("        <title>${xmlEscape(outerTitle)}</title>")
        appendLine("        <des>${xmlEscapeNewLines(outerDesc)}</des>")
        appendLine("        <action>view</action>")
        appendLine("        <type>19</type>")
        appendLine("        <url>https://support.weixin.qq.com/cgi-bin/mmsupport-bin/readtemplate?t=page/favorite_record__w_unsupport&amp;from=singlemessage&amp;isappinstalled=0</url>")
        appendLine(
            "        <recorditem><![CDATA[<recordinfo><title>${xmlEscape(outerTitle)}</title><desc>${xmlEscape(outerDesc)}</desc><datalist count=\"${rows.size}\">",
        )
        rows.forEachIndexed { index, row ->
            val sourceTime = timeFormat.format(Date(row.timeMillis)).replace(" ", "&#x20;")
            val createTime = row.timeMillis / 1000L
            val msgId = abs(base + Random.nextLong(1_000_000_000L, 9_999_999_999L) + index)
            append("<dataitem datatype=\"1\" dataid=\"\">")
            append("<datadesc>${xmlEscape(row.text)}</datadesc>")
            append("<sourcename>${xmlEscape(row.senderName)}</sourcename>")
            append("<sourceheadurl>${xmlEscape(row.senderHeadUrl)}</sourceheadurl>")
            append("<sourcetime>$sourceTime</sourcetime>")
            append("<srcMsgCreateTime>$createTime</srcMsgCreateTime>")
            append("<fromnewmsgid>$msgId</fromnewmsgid>")
            append("<dataitemsource><hashusername></hashusername></dataitemsource>")
            append("</dataitem>")
        }
        appendLine("</datalist></recordinfo>]]></recorditem>")
        appendLine("    </appmsg>")
        appendLine("    <extcommoninfo>")
        appendLine("        <media_expire_at>2000000000</media_expire_at>")
        appendLine("    </extcommoninfo>")
        appendLine("</msg>")
    }
}
