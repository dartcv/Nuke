package me.dartcv.nuke.capability.spec.moments

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Range
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(
    id = "moments.list", risk = Risk.READ,
    summary = "List the posts of Moments that WeChat has loaded on this phone, the newest first, with their likes and comments.",
)
object ListPosts : Capability<ListPosts.Request, ListPosts.Response> {
    @Model
    data class Request(
        @Doc("Only posts of this person; null for the timeline.") val author: Peer? = null,
        @Range(min = 0) val offset: Int = 0,
        @Range(min = 1, max = 100) val limit: Int = 20,
    )

    @Model
    data class Response(val posts: List<Post>)

    @Model
    data class Post(
        val postId: String,
        val author: Peer,
        @Doc("Seconds since the epoch.") val time: Long,
        @Doc("WeChat's number for what is in it: 1 pictures, 2 only a text, 3 a link, 15 a video.") val kind: Int,
        @Doc("Null without a text.") val content: Element?,
        @Doc("Whether the user likes it.") val isLiked: Boolean,
        @Doc("Friends who like it.") val likes: List<Peer>,
        val comments: List<Comment>,
    )

    @Model
    data class Comment(
        val commentId: String,
        val author: Peer,
        @Doc("Seconds since the epoch.") val time: Long,
        @Doc("Null for one without a text.") val content: Element?,
        @Doc("Whose comment it answers.") val replyTo: Peer?,
    )
}
