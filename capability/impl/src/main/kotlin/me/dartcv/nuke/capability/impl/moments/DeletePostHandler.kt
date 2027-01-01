package me.dartcv.nuke.capability.impl.moments

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.HostRequests
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.spec.moments.DeletePost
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

/** Sends the request of WeChat's own button. When the server has agreed, WeChat takes the post from this phone. */
@CapabilityHandler(DeletePost::class)
@Requires(
    queries = [
        MomentsActionQueries.Storage::class, MomentsQueries.Get::class, MomentsActionQueries.Change::class, MessageQueries.Queue::class,
        MessageQueries.Enqueue::class, MessageQueries.RequestEnd::class,
    ],
)
internal class DeletePostHandler(hooks: HookService, private val host: HostServices, private val queries: QueryResults) :
    Handler<DeletePost.Request, Unit>, Bootstrappable {
    private val posts = Posts(queries)
    private val requests = HostRequests(hooks, queries)

    override fun bootstrap() = requests.bootstrap()

    override fun handle(ctx: HandlerContext, request: DeletePost.Request, reply: Reply<Unit>) {
        val account = host.uid() ?: return reply.notReady()
        val post = Conversations.peerOf(account)?.let { posts.find(it, request.postId) }
            ?: return reply.err(ErrorCode.NOT_FOUND, "This phone has no such post of the user")
        if (ctx.isCanceled) return reply.err(ErrorCode.CANCELLED, "The call ended before anything was sent")
        if (host.uid() != account) return reply.notReady()
        val isSent = requests.send(ctx, reply, { reply.ok(Unit) }) {
            val scene = queries.constructor(MomentsActionQueries.Change).apply { isAccessible = true }.newInstance(post.id, DELETE)
            Members.invoke(queries.method(MessageQueries.Enqueue), Members.invoke(queries.method(MessageQueries.Queue), null), scene)
        }
        if (!isSent) reply.hostRejected(0, "WeChat did not take the request")
    }

    private companion object {
        const val DELETE = 1
    }
}
