package me.dartcv.nuke.feature.message

import android.view.View
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.message.AddNote
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.chat.refillRows
import me.dartcv.nuke.feature.chat.watchRows
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File
import java.text.DateFormat
import java.util.Collections
import java.util.Date
import java.util.WeakHashMap

/** Messages stay when others recall them, or an administrator does. What the user recalls goes as ever. */
@Feature(id = "message.keep_recalled", category = Category.MESSAGE, hotToggle = true)
@Requires(
    queries = [
        MessageQueries.Recall::class, MessageQueries.ByServerId::class,
        ChatScreenQueries.BindRow::class, ChatScreenQueries.RowMessage::class, ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class,
    ],
    capabilities = [AddNote::class],
)
object KeepRecalled : FeatureEntry {
    enum class Display { NOTE, MARK }

    val display = enumSetOption(Display.NOTE, Display.MARK)

    override fun FeatureScope.install() {
        val messageOf = queries.method(MessageQueries.ByServerId)
        val recalled = RecalledMessages(File(folder, "recalled"))
        before(MessageQueries.Recall) {
            val peer = Conversations.peerOf(args[0] as String? ?: "") ?: return@before
            val id = args[1] as Long
            // Without the message there is nothing to keep, and WeChat has to know that it must not take it any more.
            val message = Members.invoke(messageOf, null, peer.id, id)?.let(::StoredMessage) ?: return@before
            if (message.isOwn || message.isNote) return@before
            val note = args[3] as String?
            val sent = message.createTime
            // The message, its place in the conversation and the number of unread ones stay as they are.
            returnEarly(null)
            background {
                // The server may tell it again, when WeChat reads a group from there.
                if (!recalled.add(id)) return@background
                if (Display.NOTE in config[display]) addNote(peer, note, sent)
                post { refillRows() }
            }
        }

        val faded = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
        watchRows { row ->
            val content = row.content ?: return@watchRows
            if (Display.MARK in config[display] && row.message.serverId in recalled) {
                content.alpha = FADED
                faded += content
            } else if (faded.remove(content)) {
                content.alpha = 1f
            }
        }
        onCloseUi { for (view in faded) view.alpha = 1f }
        background {
            recalled.load()
            post { refillRows() }
        }
    }

    /** [note] is what WeChat would have shown in the place of the message, with the name of who recalled it. */
    private fun FeatureScope.addNote(peer: Peer, note: String?, sent: Long) {
        val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(sent))
        val text = Strings.get(R.string.notice_recall_kept, note?.ifBlank { null } ?: Strings.get(R.string.notice_recall_unnamed), time)
        caps.newCall(AddNote, AddNote.Request(peer, text.take(MAX_NOTE))).enqueue { }
    }

    private const val FADED = 0.4f
    private const val MAX_NOTE = 500
}
