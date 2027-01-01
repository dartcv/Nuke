package me.dartcv.nuke.host.service

import me.dartcv.nuke.host.reflect.Members

/**
 * A post of Moments as WeChat keeps it, an object of its class SnsInfo. The fields are named after the columns of the table, and in the
 * two messages that it holds the names were kept too.
 */
class StoredPost(val info: Any) {
    /** Of the server; 0 while the post is still being sent. */
    val id: Long get() = number("snsId")

    /** The author's wxid. */
    val author: String get() = Members.fieldOrNull(info, "field_userName") as String? ?: ""

    /** Seconds since the epoch. */
    val createTime: Long get() = number("createTime")

    /** WeChat's number for what is in it, such as 1 for pictures. */
    val kind: Int get() = number("type").toInt()
    var isLiked: Boolean
        get() = number("likeFlag") != 0L
        set(value) = Members.set(info, "field_likeFlag", if (value) 1 else 0)

    /** In which lists the post is, as bits; the timeline is [IN_TIMELINE]. */
    var lists: Int
        get() = number("sourceType").toInt()
        set(value) = Members.set(info, "field_sourceType", value)
    val isAd: Boolean get() = lists and AD != 0

    /** Likes and comments among other things: a message of the type SnsObject. Null for a post that is still being sent. */
    val state: ByteArray? get() = Members.fieldOrNull(info, "field_attrBuf") as ByteArray?

    /** What the author published, a message of the type TimeLineObject. WeChat gives the same object to all who ask. */
    val content: Any? get() = Members.call(info, "getTimeLine")
    val text: String get() = content?.let { Members.fieldOrNull(it, "ContentDesc") } as String? ?: ""

    private fun number(column: String): Long =
        checkNotNull(Members.fieldOrNull(info, "field_$column") as? Number) { "WeChat's posts have no $column" }.toLong()

    companion object {
        const val IN_TIMELINE = 2
        private const val AD = 32
    }
}
