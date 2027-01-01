package me.dartcv.nuke.capability.spec.payment

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(
    id = "payment.accept_transfer", risk = Risk.DESTRUCTIVE, timeoutMs = 30_000,
    summary = "Accept money that somebody has transferred to the user in a chat. The sender sees that. Never pays anything and never sends money back.",
)
object AcceptTransfer : Capability<AcceptTransfer.Request, AcceptTransfer.Response> {
    /** In all cases but the first nothing has changed. */
    enum class State { ACCEPTED, ACCEPTED_BEFORE, GONE, NOT_FOR_USER }

    @Model
    data class Request(
        @Doc("Conversation that has the transfer.") val peer: Peer,
        @Doc("The id of the message with the transfer, as the event about it told.") @Size(1, 20) val msgId: String,
    )

    @Model
    data class Response(
        @Doc("ACCEPTED when this call took the money; GONE when it went back to the sender.") val state: State,
        @Doc("What was transferred, in fen, a hundredth of a yuan.") val amount: Long,
    )
}
