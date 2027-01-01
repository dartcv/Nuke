package me.dartcv.nuke.capability.spec.steps

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(id = "steps.like", risk = Risk.WRITE, timeoutMs = 30_000, summary = "Like a friend's steps in a ranking. The friend sees who did it.")
object StepLike : Capability<StepLike.Request, Unit> {
    @Model
    data class Request(
        @Doc("The friend.") val peer: Peer,
        @Doc("The ranking, from steps.rank.") @Size(min = 1, max = 128) val rankId: String,
    )
}
