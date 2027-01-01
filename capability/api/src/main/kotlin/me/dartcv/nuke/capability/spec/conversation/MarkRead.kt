package me.dartcv.nuke.capability.spec.conversation

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(id = "conversation.mark_read", risk = Risk.WRITE, summary = "Mark one conversation as read, or all of them, on this phone and the user's other devices.")
object MarkRead : Capability<MarkRead.Request, MarkRead.Response> {
    @Model
    data class Request(@Doc("Null for all conversations, those of official accounts too.") val peer: Peer? = null)

    @Model
    data class Response(@Doc("Number of conversations that had something unread.") val marked: Int)
}
