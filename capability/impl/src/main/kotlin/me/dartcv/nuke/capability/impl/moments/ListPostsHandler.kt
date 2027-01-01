package me.dartcv.nuke.capability.impl.moments

import android.database.Cursor
import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.moments.ListPosts
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.service.HostDatabase
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.protocol.codec.ProtoMessage
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.AccountQueries
import me.dartcv.nuke.query.defs.MomentsActionQueries
import me.dartcv.nuke.runtime.annotation.Requires

@CapabilityHandler(ListPosts::class)
@Requires(queries = [MomentsActionQueries.Storage::class, MomentsActionQueries.Database::class, AccountQueries.Select::class])
internal class ListPostsHandler(private val host: HostServices, queries: QueryResults) : Handler<ListPosts.Request, ListPosts.Response> {
    private val database = HostDatabase(
        queries.method(MomentsActionQueries.Storage), queries.field(MomentsActionQueries.Database), queries.method(AccountQueries.Select),
    )

    override fun handle(ctx: HandlerContext, request: ListPosts.Request, reply: Reply<ListPosts.Response>) {
        if (host.uid() == null) return reply.notReady()
        val author = request.author
        val page = "order by createTime desc limit ${request.limit} offset ${request.offset}"
        val rows = if (author == null) database.select("$POSTS and sourceType & 2 != 0 $page", read = ::post)
        else database.select("$POSTS and userName = ? $page", author.id, read = ::post)
        reply.ok(ListPosts.Response((rows ?: return reply.notReady()).filterNotNull()))
    }

    /** Null for a post of an official account. */
    private fun post(row: Cursor): ListPosts.Post? {
        val state = PostState(row.getBlob(6))
        return ListPosts.Post(
            postId = java.lang.Long.toUnsignedString(row.getLong(0)),
            author = Conversations.peerOf(row.getString(1).orEmpty()) ?: return null,
            time = row.getLong(2),
            kind = row.getInt(3),
            content = element(row.getBlob(5)?.let(ProtoMessage::parse)?.text(TEXT).orEmpty()),
            isLiked = row.getInt(4) != 0,
            likes = state.likes.mapNotNull { Conversations.peerOf(it.author) },
            comments = state.comments.mapNotNull {
                ListPosts.Comment(it.id.toString(), Conversations.peerOf(it.author) ?: return@mapNotNull null, it.time, element(it.text), Conversations.peerOf(it.replyTo))
            },
        )
    }

    private fun element(text: String): Element? = if (text.isEmpty()) null else Element.Text(text)

    private companion object {
        /** In the TimeLineObject of a post. */
        const val TEXT = 5

        /** Without those that are still being sent and ads; of sourceType, 2 is the timeline and 32 an ad. */
        const val POSTS = "select snsId, userName, createTime, type, likeFlag, content, attrBuf from SnsInfo where snsId != 0 and sourceType & 32 = 0"
    }
}
