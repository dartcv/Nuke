package me.dartcv.nuke.capability.impl.moments

import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredPost
import me.dartcv.nuke.protocol.codec.ProtoMessage
import me.dartcv.nuke.protocol.codec.ProtoValue
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.MomentsActionQueries
import me.dartcv.nuke.query.defs.MomentsQueries

/** The posts on this phone, for handlers that declare Storage, and Get and Update of [MomentsQueries]. */
internal class Posts(private val queries: QueryResults) {
    private val storage get() = Members.invoke(queries.method(MomentsActionQueries.Storage), null)

    /** Null without such a post of this author; callers may have access to some people only. */
    fun find(author: Peer, postId: String): StoredPost? {
        val id = postId.toULongOrNull()?.toLong()?.takeIf { it != 0L } ?: return null
        return Members.invoke(queries.method(MomentsQueries.Get), storage, id)?.let(::StoredPost)?.takeIf { it.author == author.id && !it.isAd }
    }

    fun update(post: StoredPost) {
        Members.invoke(queries.method(MomentsQueries.Update), storage, post.id, post.info)
    }
}

/** What people did with a post, from a message of the type SnsObject. */
internal class PostState(bytes: ByteArray?) {
    private val message = bytes?.takeIf { it.isNotEmpty() }?.let(ProtoMessage::parse)
    val likes: List<Reaction> = reactions(9)
    val comments: List<Reaction> = reactions(12)

    private fun reactions(field: Int) = message?.all(field).orEmpty().map { Reaction(ProtoMessage.parse((it as ProtoValue.Bytes).value)) }.filter { !it.isDeleted }
}

/** One like or comment. */
internal class Reaction(message: ProtoMessage) {
    val author = message.text(1)
    val text = message.text(5)
    val time = message.long(6) ?: 0
    val id = message.long(7) ?: 0
    val replyTo = message.text(9)
    val isDeleted = (message.long(13) ?: 0) != 0L
}

internal fun ProtoMessage.text(field: Int): String = bytes(field)?.decodeToString().orEmpty()
