package me.dartcv.nuke.capability.spec.message

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Range
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(id = "message.list", risk = Risk.READ, summary = "Read the messages of a conversation that are on this phone, the newest first.")
object ListMessages : Capability<ListMessages.Request, ListMessages.Response> {
    @Model
    data class Request(
        @Doc("Conversation to read.") val peer: Peer,
        @Doc("Skip this many.") @Range(min = 0) val offset: Int = 0,
        @Range(min = 1, max = 200) val limit: Int = 50,
        @Doc("Start with the oldest message instead. Then new ones do not move the others while one reads on.") val oldestFirst: Boolean = false,
    )

    @Model
    data class Response(@Doc("Fewer than the limit at the end.") val messages: List<Message>)

    @Model
    data class Message(
        @Doc("Id by which other calls take the message; null for what is not on WeChat's server.") val msgId: String?,
        @Doc("Seconds since the epoch.") val time: Long,
        @Doc("Whether the user sent it.") val isOwn: Boolean,
        @Doc("The sender's wxid; null for a line of WeChat's own, such as that somebody joined.") val senderUid: String?,
        val content: Element,
    )
}
