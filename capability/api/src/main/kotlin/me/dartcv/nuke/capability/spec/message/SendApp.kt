package me.dartcv.nuke.capability.spec.message

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Peer

/**
 * Sends a message in WeChat's app message format, whose XML the caller writes. WeChat stores it at once and sends it as it does
 * its own app messages. A message that WeChat cannot read is refused before it is stored.
 */
@CapabilitySpec(
    id = "message.send_app", risk = Risk.WRITE, timeoutMs = 30_000,
    summary = "Send an app message from XML in WeChat's own format. The message appears as if WeChat had made it. After a TIMEOUT the " +
        "message may have been sent.",
)
object SendApp : Capability<SendApp.Request, SendApp.Response> {
    @Model
    data class Request(
        @Doc("Target conversation.") val peer: Peer,
        @Doc("The message's XML, beginning with <msg>.") @Size(min = 1, max = 256 * 1024) val xml: String,
    )

    @Model
    data class Response(
        @Doc("Message id assigned by WeChat's server; null when it did not tell before the call returned.") val msgId: String?,
    )
}
