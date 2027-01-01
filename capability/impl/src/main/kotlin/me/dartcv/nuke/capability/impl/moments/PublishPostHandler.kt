package me.dartcv.nuke.capability.impl.moments

import android.graphics.BitmapFactory
import me.dartcv.nuke.capability.CapabilityHandler
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.impl.notReady
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.moments.PublishPost
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.MomentsActionQueries
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File

/** Fills WeChat's own form for a new post as its editor does. */
@CapabilityHandler(PublishPost::class)
@Requires(
    queries = [
        MomentsActionQueries.NewPost::class, MomentsActionQueries.SetText::class, MomentsActionQueries.AddPicture::class, MomentsActionQueries.Publish::class,
        MomentsActionQueries.Uploads::class, MomentsActionQueries.Upload::class,
    ],
)
internal class PublishPostHandler(private val host: HostServices, private val queries: QueryResults) : Handler<PublishPost.Request, Unit> {
    /** Replaced in tests, where Android decodes nothing. */
    internal var isPicture: (File) -> Boolean = { file ->
        BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(file.path, it) }.outWidth > 0
    }

    override fun handle(ctx: HandlerContext, request: PublishPost.Request, reply: Reply<Unit>) {
        val account = host.uid() ?: return reply.notReady()
        val content = request.content
        if (content != null && content !is Element.Text) return reply.err(ErrorCode.INVALID_ARGUMENT, "Such content can only be received")
        if (content == null && request.pictures.isEmpty()) return reply.err(ErrorCode.INVALID_ARGUMENT, "A post needs a text or a picture")
        for (path in request.pictures) {
            val file = File(path).canonicalFile
            // A module's feature may use files that it has just made there; others could publish what is in the user's chats.
            if (ctx.caller is Caller.Mcp && isPrivate(file)) return reply.err(ErrorCode.FORBIDDEN, "Pictures must not come from the files of an app")
            if (!file.isFile || !isPicture(file)) return reply.err(ErrorCode.INVALID_ARGUMENT, "One of the paths is no picture that WeChat can read")
        }
        val post = queries.constructor(MomentsActionQueries.NewPost).apply { isAccessible = true }
            .newInstance(if (request.pictures.isEmpty()) TEXT else PICTURES, null)
        if (content != null) Members.invoke(queries.method(MomentsActionQueries.SetText), post, content.text)
        for (path in request.pictures) {
            if (Members.invoke(queries.method(MomentsActionQueries.AddPicture), post, File(path).canonicalPath, "") != true) {
                return reply.hostRejected(0, "WeChat did not take a picture")
            }
        }
        if (ctx.isCanceled) return reply.err(ErrorCode.CANCELLED, "The call ended before anything was published")
        if (host.uid() != account) return reply.notReady()
        if (Members.invoke(queries.method(MomentsActionQueries.Publish), post) as Int <= 0) return reply.hostRejected(0, "WeChat did not store the post")
        Members.invoke(queries.method(MomentsActionQueries.Upload), Members.invoke(queries.method(MomentsActionQueries.Uploads), null))
        reply.ok(Unit)
    }

    private companion object {
        const val PICTURES = 1
        const val TEXT = 2

        fun isPrivate(file: File) = file.path.startsWith("/data/") || "/Android/data/" in file.path
    }
}
