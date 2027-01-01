package me.dartcv.nuke.capability.spec.conversation

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(id = "conversation.hide", risk = Risk.WRITE, summary = "Take a conversation off the list until its next message. Its messages stay.")
object HideConversation : Capability<HideConversation.Request, Unit> {
    @Model
    data class Request(val peer: Peer)
}
