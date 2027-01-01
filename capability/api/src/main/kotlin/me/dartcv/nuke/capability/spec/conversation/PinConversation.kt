package me.dartcv.nuke.capability.spec.conversation

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(id = "conversation.pin", risk = Risk.WRITE, summary = "Pin a conversation to the top of the list, or end that, on all of the user's devices.")
object PinConversation : Capability<PinConversation.Request, Unit> {
    @Model
    data class Request(val peer: Peer, @Doc("False to take it from the top.") val pinned: Boolean)
}
