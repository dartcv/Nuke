package me.dartcv.nuke.capability.spec.contact

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(
    id = "contact.accept_request", risk = Risk.WRITE, timeoutMs = 30_000,
    summary = "Accept somebody who has asked to be the user's friend, as the page with new friends does. A few seconds later they are in the list of friends.",
)
object AcceptRequest : Capability<AcceptRequest.Request, Unit> {
    @Model
    data class Request(@Doc("Who has asked.") val peer: Peer)
}
