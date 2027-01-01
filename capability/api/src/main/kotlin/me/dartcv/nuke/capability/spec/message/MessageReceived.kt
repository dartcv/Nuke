package me.dartcv.nuke.capability.spec.message

import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Event
import me.dartcv.nuke.capability.EventSpec
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer

@EventSpec(id = "message.received", risk = Risk.READ, summary = "A new message of a friend or in a group arrived that is not older than ten minutes.")
object MessageReceived : Event<MessageReceived.Payload> {
    @Model
    data class Payload(
        val peer: Peer,
        @Doc("The sender's wxid; from a friend the same as the id of the conversation.") val senderUid: String,
        @Doc("Message id assigned by WeChat's server.") val msgId: String,
        @Doc("Seconds since the epoch.") val time: Long,
        val content: Element,
    )
}
