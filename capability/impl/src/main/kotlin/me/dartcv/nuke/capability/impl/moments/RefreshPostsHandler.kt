package me.dartcv.nuke.capability.impl.moments

import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.HostRequests
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.spec.moments.RefreshPosts
import me.dartcv.nuke.capability.spi.Bootstrappable
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.query.defs.MomentsActionQueries
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.HookService

/** Sends the request by which WeChat loads posts ahead of time, without the conditions that it has for that. */
@CapabilityHandler(RefreshPosts::class)
@Requires(
    queries = [
        MomentsActionQueries.Refresh::class, MomentsActionQueries.BeginLoading::class, MomentsActionQueries.EndLoading::class,
        MessageQueries.Queue::class, MessageQueries.Enqueue::class, MessageQueries.RequestEnd::class,
    ],
)
internal class RefreshPostsHandler(hooks: HookService, private val host: HostServices, private val queries: QueryResults) :
    Handler<Unit, Unit>, Bootstrappable {
    private val requests = HostRequests(hooks, queries)

    override fun bootstrap() = requests.bootstrap()

    override fun handle(ctx: HandlerContext, request: Unit, reply: Reply<Unit>) {
        if (host.uid() == null) return reply.notReady()
        // WeChat lets go of the mark at the end of the request, so nothing may fail in between.
        val scene = queries.constructor(MomentsActionQueries.Refresh).apply { isAccessible = true }.newInstance()
        val queue = Members.invoke(queries.method(MessageQueries.Queue), null)
        if (Members.invoke(queries.method(MomentsActionQueries.BeginLoading), null, TIMELINE) != true) {
            return reply.err(ErrorCode.NOT_READY, "WeChat is loading posts already", retryable = true)
        }
        val isSent = requests.send(ctx, reply, { reply.ok(Unit) }, accepted = NOT_ALL) { Members.invoke(queries.method(MessageQueries.Enqueue), queue, scene) }
        if (isSent) return
        Members.invoke(queries.method(MomentsActionQueries.EndLoading), null, TIMELINE)
        reply.hostRejected(0, "WeChat did not take the request")
    }

    private companion object {
        /** WeChat's name for the timeline among its lists. */
        const val TIMELINE = "@__weixintimtline"

        /** The server's code for an answer with the newest posts that do not reach down to those that were there. */
        const val NOT_ALL = 207
    }
}
