package me.dartcv.nuke.capability.spec.moments

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(
    id = "moments.like", risk = Risk.WRITE, timeoutMs = 30_000,
    summary = "Like a post of Moments, or take the like back. The author and friends of both see it.",
)
object LikePost : Capability<LikePost.Request, Unit> {
    @Model
    data class Request(
        @Doc("The author of the post.") val author: Peer,
        @Doc("The post, from moments.list.") @Size(min = 1, max = 20) val postId: String,
        @Doc("False takes a like back.") val liked: Boolean = true,
    )
}
