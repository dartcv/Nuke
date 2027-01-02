package me.dartcv.nuke.host.service

import me.dartcv.nuke.host.reflect.Members

/**
 * A message as WeChat keeps it in its table. The name of its class is obfuscated, but its fields are named after the columns, since
 * WeChat itself looks them up by name.
 */
class StoredMessage(val message: Any) {
    /** Its id on this phone, unique within the chat's table; 0 before it is stored. */
    val id: Long get() = number("msgId")
    val serverId: Long get() = number("msgSvrId")
    val type: Int get() = number("type").toInt()
    val status: Int get() = number("status").toInt()

    /** Also true for what the user sent on another device. */
    val isOwn: Boolean get() = number("isSend") != 0L

    /** Milliseconds. */
    val createTime: Long get() = number("createTime")
    val talker: String get() = text("talker")
    val content: String get() = text("content")

    /** Names the picture, voice or sticker that belongs to it; how, depends on the type. */
    val mediaPath: String get() = text("imgPath")

    val isApp: Boolean get() = type and 0xffff == APP

    /** Whether it is of a type that WeChat itself forwards. */
    val canBeForwarded: Boolean get() = type in FORWARDED || isApp && type !in NOT_FORWARDED

    /** Whether it is one of the user's own that WeChat may still recall; how old it may be, only the server knows. */
    val canBeRecalled: Boolean get() = isOwn && serverId != 0L && (type == VOICE || canBeForwarded)

    /** A line of WeChat's own in the middle of the chat, which nobody wrote: that somebody took back a message, joined, or was patted. */
    val isNote: Boolean get() = isNote(type)

    val isInGroup: Boolean get() = talker.endsWith("@chatroom") || talker.endsWith("@im.chatroom")

    /** Who wrote it, where the message says so: in a group, unless it is the user's own; null otherwise. */
    val sender: String? get() = if (isInGroup && !isOwn) splitSender(content).first else null

    /** The content without the [sender], which it starts with. */
    val body: String get() = if (isInGroup && !isOwn) splitSender(content).second else content

    /** What the content of a voice says: the sender, the length in ms, which is 0 until the voice is there, and 1 once it was heard. Null for others. */
    val voice: Voice?
        get() {
            val parts = if (type == VOICE) content.trimEnd('\n', ':').split(':') else emptyList()
            return if (parts.size < 3) null else Voice(parts[parts.size - 2].toIntOrNull() ?: 0, isHeard = parts.last() == "1")
        }

    class Voice(val lengthMs: Int, val isHeard: Boolean)

    private fun number(column: String): Long =
        checkNotNull(Members.fieldOrNull(message, "field_$column") as? Number) { "WeChat's messages have no $column" }.toLong()

    private fun text(column: String): String = Members.fieldOrNull(message, "field_$column") as String? ?: ""

    companion object {
        const val TEXT = 1
        const val PICTURE = 3
        const val VOICE = 34
        const val CARD = 42
        const val VIDEO = 43
        const val STICKER = 47
        const val LOCATION = 48

        /** Links, files, quotes and much more, whose content is XML: the lower half of [type]; many kinds have an upper half of their own. */
        const val APP = 49

        /** A file, and a text that quotes another message. */
        const val FILE = 1090519089
        const val QUOTE = 822083633

        const val TRANSFER = 419430449
        const val RED_PACKET = 436207665

        /** Gifts from WeChat's shops, of two kinds that it treats alike. */
        val GIFTS = setOf(-2130706383, -2113929167)

        /** The most common of the notes. */
        const val NOTE = 10000

        fun isNote(type: Int): Boolean = type in NOTES

        /** With the card of somebody at WeCom and a video of an old kind. */
        private val FORWARDED = setOf(TEXT, PICTURE, CARD, 66, VIDEO, 62, STICKER, LOCATION)

        /** Transfers, two kinds of red packets and the notices of services. */
        private val NOT_FORWARDED = setOf(TRANSFER, RED_PACKET, 469762097, 318767153)

        /** The list is WeChat's. */
        private val NOTES = setOf(
            64, NOTE, 10002, 268445456, 268445458, 285222674, 570425393, 603979825, 889192497, 922746929, 1077936177, -1879048191,
        )
    }
}

/** The sender of what somebody else wrote in a group, which its content starts with, and the content without that; null when there is none. */
fun splitSender(content: String): Pair<String?, String> {
    val start = SENDER.matchAt(content, 0) ?: return null to content
    return start.groupValues[1] to content.substring(start.range.last + 1)
}

/** The sender's wxid and a colon, and with most types a line break after that. */
private val SENDER = Regex("([\\w.@-]+):\r?\n?")
