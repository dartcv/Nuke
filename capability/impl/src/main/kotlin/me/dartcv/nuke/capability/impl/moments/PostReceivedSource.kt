package me.dartcv.nuke.capability.impl.moments

import me.dartcv.nuke.capability.EventSource
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.moments.PostReceived
import me.dartcv.nuke.capability.spi.Bootstrappable
import me.dartcv.nuke.capability.spi.EventSink
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredPost
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.MomentsActionQueries
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.hook.Outcome

/** WeChat stores each post of an answer together with what it had of it before, which is nothing for a new one. */
@EventSource(PostReceived::class)
@Requires(queries = [MomentsQueries.StorePost::class, MomentsQueries.Get::class, MomentsActionQueries.Storage::class])
internal class PostReceivedSource(
    private val hooks: HookService,
    private val queries: QueryResults,
    private val sink: EventSink<PostReceived.Payload>,
) : Bootstrappable {
    internal var now: () -> Long = System::currentTimeMillis

    override fun bootstrap() {
        hooks.after(queries.method(MomentsQueries.StorePost)) {
            val id = (outcome as? Outcome.Returned)?.value as? Long ?: return@after
            if (args[0] != null || id == 0L) return@after
            val storage = Members.invoke(queries.method(MomentsActionQueries.Storage), null)
            Members.invoke(queries.method(MomentsQueries.Get), storage, id)?.let { received(StoredPost(it)) }
        }
    }

    private fun received(post: StoredPost) {
        if (post.isAd || now() / 1000 - post.createTime > DAY_S) return
        val author = Conversations.peerOf(post.author) ?: return
        val content = post.text.ifEmpty { null }?.let(Element::Text)
        sink.emit(PostReceived.Payload(author, java.lang.Long.toUnsignedString(post.id), post.createTime, post.kind, content))
    }

    private companion object {
        const val DAY_S = 24 * 60 * 60
    }
}
