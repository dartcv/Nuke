package me.dartcv.nuke.feature.chat

import android.view.View
import android.widget.RelativeLayout
import me.dartcv.nuke.feature.api.DetailRow
import me.dartcv.nuke.feature.api.DetailSection
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.feature.common.dateText
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.message.addToMessageMenu
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Writes the exact time of the messages over their avatars or above them, and adds an item to their menu that shows what WeChat has stored of one. */
@Feature(id = "chat.message_details", category = Category.CHAT, hotToggle = true)
@Requires(
    queries = [
        ChatScreenQueries.BindRow::class, ChatScreenQueries.RowMessage::class, ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class,
        MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class,
    ],
)
object MessageDetails : FeatureEntry {
    val onAvatar = boolOption(default = true)
    val avatarFormat = stringOption(maxLength = 64)

    /** In place of the times that WeChat shows there itself; the options below are for it alone. */
    val aboveMessage = boolOption()
    val format = stringOption(maxLength = 64)

    /** Otherwise only where WeChat shows a time itself. */
    val everyMessage = boolOption(default = true)
    val withIds = boolOption()

    override fun FeatureScope.install() = installWith({ it.context.dp(AvatarTimes.ABOVE_DP).toInt() }, AvatarTimes(this)::write)

    /** For tests, whose views have no context and keep no text. [write] gets null where no time is to be seen over the avatar. */
    internal fun FeatureScope.installWith(space: (View) -> Int, write: (RelativeLayout, String?) -> Unit) {
        val above = TopSpace(this)
        watchRows { row ->
            val frame = row.avatarFrame as? RelativeLayout
            val time = if (frame != null && config[onAvatar] && row.showsAvatar) timeOf(row.message) else null
            frame?.let { write(it, time) }
            above[row.view] = if (time == null) 0 else space(row.view)
            if (config[aboveMessage]) writeAbove(row)
        }
        addToMessageMenu(R.string.menu_message_details, "info", fits = { true }) { message -> ui.dialog { contentOf(message) } }
    }

    /** Null for what was never sent, such as a line of WeChat's own. */
    private fun FeatureScope.timeOf(message: StoredMessage): String? =
        if (message.createTime == 0L) null else dateText(message.createTime, config[avatarFormat], "HH:mm:ss")

    /** WeChat writes and hides this time each time it fills a row, so nothing here needs to be undone. */
    private fun FeatureScope.writeAbove(row: ChatRow) {
        val time = row.time ?: return
        if (row.message.createTime == 0L || time.visibility != View.VISIBLE && !config[everyMessage]) return
        time.text = lineOf(row.message, config[format], config[withIds])
        time.visibility = View.VISIBLE
    }

    internal fun lineOf(message: StoredMessage, format: String, withIds: Boolean): String {
        val time = dateText(message.createTime, format)
        return if (withIds) "$time\n${message.type} · ${message.id} · ${message.serverId}" else time
    }

    private fun contentOf(message: StoredMessage) = DialogContent(
        title = Strings.get(R.string.menu_message_details),
        sections = listOf(
            DetailSection(Strings.get(R.string.message_details_message), rowsOf(message)),
            DetailSection(Strings.get(R.string.message_details_content), listOf(DetailRow(Strings.get(R.string.message_details_text), message.body))),
        ),
        buttons = listOf(DialogButton(Strings.get(R.string.web_close))),
    )

    private fun rowsOf(message: StoredMessage): List<DetailRow> = listOf(
        R.string.message_details_time to dateText(message.createTime),
        R.string.message_details_type to message.type.toString(),
        R.string.message_details_sender to message.sender.orEmpty(),
        R.string.message_details_peer to message.talker,
        R.string.message_details_id to message.id.toString(),
        R.string.message_details_server_id to message.serverId.toString(),
        R.string.message_details_media to message.mediaPath,
    ).filter { it.second.isNotEmpty() }.map { (label, value) -> DetailRow(Strings.get(label), value) }
}
