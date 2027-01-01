package me.dartcv.nuke.capability.spec.moments

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(
    id = "moments.comment", risk = Risk.WRITE, timeoutMs = 30_000,
    summary = "Comment on a post of Moments or answer a comment there. The author and friends of both see it. " +
        "After a TIMEOUT it may have been sent; look before doing it again.",
)
object CommentPost : Capability<CommentPost.Request, Unit> {
    @Model
    data class Request(
        @Doc("The author of the post.") val author: Peer,
        @Doc("The post, from moments.list.") @Size(min = 1, max = 20) val postId: String,
        @Doc("A text; other things can only be received.") val content: Element,
        @Doc("The comment that this one answers, from moments.list; null for none.") @Size(min = 1, max = 20) val replyTo: String? = null,
    )
}
