package me.dartcv.nuke.capability.spec.payment

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(
    id = "payment.open_red_packet", risk = Risk.DESTRUCTIVE, timeoutMs = 30_000,
    summary = "Open a red packet in a chat and keep the money in it. The others in the chat see that; it cannot be undone. Never pays anything.",
)
object OpenRedPacket : Capability<OpenRedPacket.Request, OpenRedPacket.Response> {
    /** In all cases but the first nothing has changed. */
    enum class State { TAKEN, TAKEN_BEFORE, EMPTY, EXPIRED, NOT_FOR_USER }

    @Model
    data class Request(
        @Doc("Conversation that has the red packet.") val peer: Peer,
        @Doc("The id of the message with the red packet, as the event about it told.") @Size(1, 20) val msgId: String,
    )

    @Model
    data class Response(
        @Doc("TAKEN when this call opened it; otherwise why there was nothing to open.") val state: State,
        @Doc("What the user got by this call, in fen, a hundredth of a yuan; 0 unless the state is TAKEN.") val amount: Long,
    )
}
