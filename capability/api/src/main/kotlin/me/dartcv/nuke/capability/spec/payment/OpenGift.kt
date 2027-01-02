package me.dartcv.nuke.capability.spec.payment

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(
    id = "payment.open_gift", risk = Risk.DESTRUCTIVE, timeoutMs = 30_000,
    summary = "Open a gift that somebody sent to a chat, or take part in its draw. The others in the chat can see that; it cannot be undone. Never accepts the gift, since that needs an address: the user does it in WeChat within 24 hours, or the gift goes back.",
)
object OpenGift : Capability<OpenGift.Request, OpenGift.Response> {
    /** In all cases but the first two nothing has changed. */
    enum class State { TAKEN, JOINED, TAKEN_BEFORE, GONE, NOT_FOR_USER }

    @Model
    data class Request(
        @Doc("Conversation that has the gift.") val peer: Peer,
        @Doc("The id of the message with the gift, as the event about it told.") @Size(1, 20) val msgId: String,
    )

    @Model
    data class Response(
        @Doc("TAKEN when the gift now waits for the user to accept it, JOINED when its draw comes later; otherwise why there was nothing to open.") val state: State,
        @Doc("What WeChat says about the gift now; may be empty.") val words: String,
    )
}
