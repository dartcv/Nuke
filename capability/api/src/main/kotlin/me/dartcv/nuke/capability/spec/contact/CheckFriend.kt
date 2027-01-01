package me.dartcv.nuke.capability.spec.contact

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Peer

/**
 * WeChat has no question for this. Before a transfer it asks for the name to show, which it gets only between friends.
 * Not READ although nothing changes: who may only read should not be able to wear out the account.
 */
@CapabilitySpec(
    id = "contact.check", risk = Risk.WRITE, timeoutMs = 20_000,
    summary = "Ask WeChat's payment server whether a friend still has the user as a friend, as WeChat does before a transfer. The friend sees nothing of it. " +
        "Each call is a request to the server: ask rarely and with pauses, or WeChat may limit the account.",
)
object CheckFriend : Capability<CheckFriend.Request, CheckFriend.Response> {
    @Model
    data class Request(val peer: Peer)

    @Model
    data class Response(
        @Doc("False when the server gives no name for the friend: mostly because they have deleted or blocked the user, but also when they never verified their account.")
        val isConfirmed: Boolean,
        @Doc("What the server says in the user's language when it does not confirm; null when it says nothing.") val reason: String?,
    )
}
