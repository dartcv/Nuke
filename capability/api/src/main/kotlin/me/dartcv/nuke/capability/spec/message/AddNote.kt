package me.dartcv.nuke.capability.spec.message

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(
    id = "message.add_note", risk = Risk.WRITE,
    summary = "Put a small grey line into a conversation, at its end and only on this phone. Nothing is sent and nobody else sees it.",
)
object AddNote : Capability<AddNote.Request, Unit> {
    @Model
    data class Request(
        @Doc("Conversation to put it in.") val peer: Peer,
        @Doc("One short sentence.") @Size(1, 500) val text: String,
    )
}
