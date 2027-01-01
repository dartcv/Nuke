package me.dartcv.nuke.capability.spec.message

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(
    id = "message.forward", risk = Risk.WRITE,
    summary = "Send a message that is on this phone to a friend or a group, also to the conversation it is from. Not for calls, " +
        "red packets and transfers; of a reply only the text goes, and a voice arrives as one of the user's own. The answer says that WeChat has taken it over, not that it has arrived.",
)
object ForwardMessage : Capability<ForwardMessage.Request, Unit> {
    @Model
    data class Request(
        @Doc("Conversation that has the message.") val from: Peer,
        @Doc("The message's id, as a received message tells it.") @Size(1, 20) val msgId: String,
        @Doc("Target conversation.") val to: Peer,
    )
}
