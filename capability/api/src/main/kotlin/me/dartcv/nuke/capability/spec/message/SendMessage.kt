package me.dartcv.nuke.capability.spec.message

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer

/**
 * A text takes a moment; the rest of the time is for a bad connection. Features of the module may name any file by its path, which has
 * to stay there for a while: WeChat uploads it after the call.
 */
@CapabilitySpec(
    id = "message.send", risk = Risk.WRITE, timeoutMs = 30_000,
    summary = "Send a text, a link, or a file as a picture, video, voice, sticker or document to a friend or a group. After a TIMEOUT the message may have been " +
        "sent or may still be; look before sending it again.",
)
object SendMessage : Capability<SendMessage.Request, SendMessage.Response> {
    @Model
    data class Request(
        @Doc("Target conversation.") val peer: Peer,
        @Doc("What to send; the type other can only be received.") val content: Element,
        @Doc("A short line that everybody sees below the text, drawn as if the text quoted it; null for none. Only with a text.") @Size(1, 100) val note: String? = null,
    )

    @Model
    data class Response(
        @Doc("Message id assigned by WeChat's server, which has taken the message; null when it did not tell, and for a file, which WeChat still uploads.") val msgId: String?,
    )
}
