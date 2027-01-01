package me.dartcv.nuke.capability.impl.conversation

import android.database.Cursor
import me.dartcv.nuke.capability.model.Conversation
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.host.service.HostDatabase
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/** Reads the conversations that WeChat keeps. All are null while the account has no database. For a worker. */
internal class ConversationReader(private val database: HostDatabase) {
    /** Those with friends and in groups that are not hidden, in the order of the main screen. */
    fun all(): List<Conversation>? = database.select("$SELECT where coalesce(c.parentRef, '') != 'hidden_conv_parent' order by c.flag desc", read = ::conversation)?.filterNotNull()

    fun find(id: String): List<Conversation>? = database.select("$SELECT where c.username = ?", id, read = ::conversation)?.filterNotNull()

    /** The ids of all with something unread. Those inside of a box, as official accounts are, come before the box, which counts them. */
    fun unread(): List<String>? = database.select(
        "select username from rconversation where unReadCount > 0 or unReadMuteCount > 0 or attrflag & $MARKED_UNREAD != 0 " +
            "order by coalesce(parentRef, '') = ''",
    ) { it.getString(0) }

    private fun conversation(row: Cursor): Conversation? {
        val id = row.getString(0)
        val peer = Conversations.peerOf(id) ?: return null
        val name = (1..3).firstNotNullOfOrNull { column -> row.getString(column)?.takeIf(String::isNotBlank) } ?: id
        val isMuted = if (peer.type == PeerType.GROUP) !notifies(row.getBlob(8)) else row.getLong(7) and MUTED != 0L
        return Conversation(peer, name, row.getLong(4).toInt(), isPinned = row.getLong(5) and PINNED != 0L, isMuted, row.getLong(6) / 1000)
    }

    /**
     * Whether a group's messages come with a notification. WeChat has this only in a column where it packs several values without
     * names: in braces numbers, and texts with their length before them. An empty one stands for what is usual.
     */
    private fun notifies(packed: ByteArray?): Boolean {
        if (packed == null || packed.isEmpty()) return true
        val values = ByteBuffer.wrap(packed)
        fun skip(bytes: Int) = values.position(values.position() + bytes)
        fun skipText() = skip(values.getShort().toInt())
        return try {
            skip(1 + 4 + 4)
            skipText()
            skip(8 + 4)
            repeat(2) { skipText() }
            skip(4 + 4)
            repeat(2) { skipText() }
            values.getInt() != 0
        } catch (_: BufferUnderflowException) {
            true
        } catch (_: IllegalArgumentException) {
            true
        }
    }

    private companion object {
        const val SELECT = "select c.username, r.conRemark, r.nickname, g.displayname, c.unReadCount, c.flag, c.conversationTime, r.type, r.lvbuff " +
            "from rconversation c left join rcontact r on r.username = c.username left join chatroom g on g.chatroomname = c.username"

        /** In the column by which WeChat sorts, above the time. */
        const val PINNED = 1L shl 62
        const val MUTED = 512L

        /** The user has marked it as unread; there need be no new message. */
        const val MARKED_UNREAD = 1 shl 20
    }
}
