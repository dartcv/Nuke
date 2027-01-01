@file:Suppress("PropertyName", "unused")

package me.dartcv.nuke.feature.moments

/** Stand-ins for WeChat's post, the messages in it, and the form that the timeline has for it. */
internal class HostPost(
    @JvmField var field_snsId: Long = 1,
    @JvmField var field_userName: String = "wxid_a",
    @JvmField var field_sourceType: Int = 2,
    @JvmField var field_createTime: Int = 1_000,
    @JvmField var field_type: Int = 1,
    @JvmField var field_likeFlag: Int = 0,
    @JvmField var field_attrBuf: ByteArray? = null,
    text: String = "",
) {
    private val content = HostContent(text)
    fun getTimeLine(): Any = content
    fun removeSourceFlag(list: Int) {
        field_sourceType = field_sourceType and list.inv()
    }
}

internal class HostContent(@JvmField var ContentDesc: String)

internal class HostRow(private val post: HostPost) {
    fun toStored(): HostPost = post
    fun timeText(): String = "1 hour ago"
}

/** Its bytes are the comments, one on each line: id, author and text. */
internal class HostState {
    @JvmField var NoChange = 0
    @JvmField var CommentCount = 0
    @JvmField var CommentUserListCount = 0
    @JvmField val CommentUserList = java.util.LinkedList<HostComment>()

    fun parseFrom(bytes: ByteArray): HostState = apply {
        for (line in bytes.decodeToString().lines().filter { it.isNotEmpty() }) {
            val (id, author, text) = line.split(' ', limit = 3)
            CommentUserList += HostComment().also { it.g = id.toInt(); it.a = author; it.e = text }
        }
        CommentCount = CommentUserList.size
        CommentUserListCount = CommentCount
    }

    override fun toString() = CommentUserList.joinToString("\n") { "${it.g} ${it.a} ${it.e}" }

    companion object {
        fun of(vararg comments: String) = HostState().parseFrom(comments.joinToString("\n").toByteArray())
    }
}

/** Has the protobuf fields 1, 5 and 7 under other names, as WeChat's class does. */
internal class HostComment {
    @JvmField var a: String? = null
    @JvmField var e: String? = null
    @JvmField var g = 0

    fun parseFrom(bytes: ByteArray): HostComment = apply {
        when (bytes.firstOrNull()?.toInt()) {
            1 shl 3 or 2 -> a = ""
            5 shl 3 or 2 -> e = ""
            7 shl 3 -> g = bytes[1].toInt()
        }
    }
}
