package me.dartcv.nuke.capability.spec.contact

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(
    id = "contact.set_remark", risk = Risk.WRITE,
    summary = "Give a friend a name that only the user sees, on all of the user's devices.",
)
object SetRemark : Capability<SetRemark.Request, Unit> {
    @Model
    data class Request(
        val peer: Peer,
        @Doc("Empty to show the friend's own nickname again.") @Size(min = 0, max = 50) val name: String,
    )
}
