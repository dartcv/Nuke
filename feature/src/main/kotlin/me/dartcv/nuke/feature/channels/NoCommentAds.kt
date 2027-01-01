package me.dartcv.nuke.feature.channels

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.ChannelsQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Takes the ads from the comments of Channels as they come from the server, and lets one write longer comments. */
@Feature(id = "channels.no_comment_ads", category = Category.CHANNELS, hotToggle = true)
@Requires(queries = [ChannelsQueries.Comments::class, ChannelsQueries.MoreComments::class, ChannelsQueries.CommentLimits::class])
object NoCommentAds : FeatureEntry {
    val longComments = boolOption()

    /** The type of a comment that is an ad. */
    private const val AD = 1

    /** The place of the comments in both answers of the server. */
    private const val COMMENTS = 1

    override fun FeatureScope.install() {
        before(ChannelsQueries.Comments, ChannelsQueries.MoreComments) {
            removeAds(Members.call(args[3] ?: return@before, "getList", COMMENTS))
        }
        after(ChannelsQueries.CommentLimits) {
            if (!config[longComments]) return@after
            Members.call(receiver!!, "setCommentTextLimit", 1_000_000)
            Members.call(receiver!!, "setCommentTextLineLimit", 10_000)
        }
    }

    private fun removeAds(comments: Any?) {
        if (comments !is MutableList<*>) return
        comments.removeAll { it != null && Members.call(it, "getComment_type") == AD }
        comments.forEach { if (it != null) removeAds(Members.call(it, "getLevelTwoComment")) }
    }
}
