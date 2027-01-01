package me.dartcv.nuke.capability.spec.contact

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(
    id = "contact.delete", risk = Risk.DESTRUCTIVE, timeoutMs = 30_000,
    summary = "Delete a friend, as the page about them does. Only a new friend request can bring them back. After a TIMEOUT WeChat may still delete them.",
)
object DeleteFriend : Capability<DeleteFriend.Request, Unit> {
    @Model
    data class Request(
        val peer: Peer,
        @Doc("Whether the messages with the friend go, too.") val deleteHistory: Boolean = false,
    )
}
