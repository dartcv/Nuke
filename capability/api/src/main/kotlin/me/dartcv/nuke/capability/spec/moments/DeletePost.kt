package me.dartcv.nuke.capability.spec.moments

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size

@CapabilitySpec(
    id = "moments.delete", risk = Risk.DESTRUCTIVE, timeoutMs = 30_000,
    summary = "Delete a post of the user from Moments for everybody, with its likes and comments. It cannot be brought back.",
)
object DeletePost : Capability<DeletePost.Request, Unit> {
    @Model
    data class Request(@Doc("A post of the user, from moments.list.") @Size(min = 1, max = 20) val postId: String)
}
