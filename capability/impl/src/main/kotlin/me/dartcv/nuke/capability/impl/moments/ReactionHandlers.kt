package me.dartcv.nuke.capability.impl.moments

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.HostRequests
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.moments.CommentPost
import me.dartcv.nuke.capability.spec.moments.LikePost
import me.dartcv.nuke.capability.spi.Bootstrappable
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.query.defs.MomentsActionQueries
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.HookService

private const val LIKE = 1
private const val COMMENT = 2

private fun Reply<*>.noSuchPost() = err(ErrorCode.NOT_FOUND, "This phone has no such post of that author")

/** As the timeline does it: what the server answers goes into the post, the user's own like WeChat's screens note themselves. */
@CapabilityHandler(LikePost::class)
@Requires(
    queries = [
        MomentsActionQueries.Storage::class, MomentsQueries.Get::class, MomentsQueries.Update::class, MomentsActionQueries.Comment::class,
        MomentsActionQueries.Unlike::class, MessageQueries.Enqueue::class, MessageQueries.RequestEnd::class,
    ],
)
internal class LikePostHandler(hooks: HookService, private val host: HostServices, private val queries: QueryResults) :
    Handler<LikePost.Request, Unit>, Bootstrappable {
    private val posts = Posts(queries)
    private val requests = HostRequests(hooks, queries)

    override fun bootstrap() = requests.bootstrap()

    override fun handle(ctx: HandlerContext, request: LikePost.Request, reply: Reply<Unit>) {
        val account = host.uid() ?: return reply.notReady()
        val post = posts.find(request.author, request.postId) ?: return reply.noSuchPost()
        if (post.isLiked == request.liked) return reply.ok(Unit)
        if (ctx.isCanceled) return reply.err(ErrorCode.CANCELLED, "The call ended before anything was sent")
        if (host.uid() != account) return reply.notReady()
        val finish = {
            // The server's answer has changed the post meanwhile.
            posts.find(request.author, request.postId)?.let { posts.update(it.apply { isLiked = request.liked }) }
            reply.ok(Unit)
        }
        val isSent = requests.send(ctx, reply, finish) {
            if (request.liked) Members.invoke(queries.method(MomentsActionQueries.Comment), null, post.info, LIKE, "", 0L, "", false, 0)
            else Members.invoke(queries.method(MomentsActionQueries.Unlike), null, Members.call(post.info, "getSnsId"))
        }
        if (isSent) return
        // A like that is still waiting to be sent is only taken out of the queue.
        if (request.liked) reply.hostRejected(0, "WeChat did not take the like") else finish()
    }
}

@CapabilityHandler(CommentPost::class)
@Requires(
    queries = [
        MomentsActionQueries.Storage::class, MomentsQueries.Get::class, MomentsQueries.Update::class, MomentsActionQueries.Comment::class,
        MessageQueries.Enqueue::class, MessageQueries.RequestEnd::class,
    ],
)
internal class CommentPostHandler(hooks: HookService, private val host: HostServices, private val queries: QueryResults) :
    Handler<CommentPost.Request, Unit>, Bootstrappable {
    private val posts = Posts(queries)
    private val requests = HostRequests(hooks, queries)

    override fun bootstrap() = requests.bootstrap()

    override fun handle(ctx: HandlerContext, request: CommentPost.Request, reply: Reply<Unit>) {
        val account = host.uid() ?: return reply.notReady()
        val content = request.content as? Element.Text ?: return reply.err(ErrorCode.INVALID_ARGUMENT, "Such content can only be received")
        val post = posts.find(request.author, request.postId) ?: return reply.noSuchPost()
        val answered = request.replyTo?.let { id ->
            PostState(post.state).comments.find { it.id.toString() == id } ?: return reply.err(ErrorCode.NOT_FOUND, "The post has no such comment")
        }
        if (ctx.isCanceled) return reply.err(ErrorCode.CANCELLED, "The call ended before the comment was sent")
        if (host.uid() != account) return reply.notReady()
        val isSent = requests.send(ctx, reply, { reply.ok(Unit) }) {
            Members.invoke(
                queries.method(MomentsActionQueries.Comment), null,
                post.info, COMMENT, content.text, answered?.id ?: 0L, answered?.author.orEmpty(), false, 0,
            )
        }
        if (!isSent) reply.hostRejected(0, "WeChat did not take the comment")
    }
}
