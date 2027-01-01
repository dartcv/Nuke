package me.dartcv.nuke.capability.spec.message

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(
    id = "message.recall", risk = Risk.DESTRUCTIVE, timeoutMs = 20_000,
    summary = "Take back a message that the user has sent. The server allows it only for a few minutes; the others see that something was recalled.",
)
object RecallMessage : Capability<RecallMessage.Request, Unit> {
    @Model
    data class Request(
        @Doc("Conversation that has the message.") val peer: Peer,
        @Doc("The message's id, as sending it told.") @Size(1, 20) val msgId: String,
    )
}
