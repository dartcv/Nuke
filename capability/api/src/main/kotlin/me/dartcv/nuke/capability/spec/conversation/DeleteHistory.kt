package me.dartcv.nuke.capability.spec.conversation

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Peer

/** WeChat deletes slowly where there are many messages. */
@CapabilitySpec(
    id = "conversation.delete_history", risk = Risk.DESTRUCTIVE, timeoutMs = 60_000,
    summary = "Delete all messages of a conversation from this phone and take it off the list. They cannot be restored. After a TIMEOUT WeChat goes on deleting.",
)
object DeleteHistory : Capability<DeleteHistory.Request, Unit> {
    @Model
    data class Request(val peer: Peer)
}
