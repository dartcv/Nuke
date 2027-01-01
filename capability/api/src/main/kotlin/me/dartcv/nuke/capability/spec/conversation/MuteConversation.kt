package me.dartcv.nuke.capability.spec.conversation

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(id = "conversation.mute", risk = Risk.WRITE, summary = "Mute a friend or a group, or end that, on all of the user's devices.")
object MuteConversation : Capability<MuteConversation.Request, Unit> {
    @Model
    data class Request(val peer: Peer, @Doc("False to get notifications again.") val muted: Boolean)
}
