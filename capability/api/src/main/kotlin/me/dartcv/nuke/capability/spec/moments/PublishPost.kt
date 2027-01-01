package me.dartcv.nuke.capability.spec.moments

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Element

/** Uploading takes as long as the connection needs, and WeChat goes on with it after a restart; so nobody waits for its end. */
@CapabilitySpec(
    id = "moments.publish", risk = Risk.WRITE, timeoutMs = 30_000,
    summary = "Publish a post in Moments that all friends of the user can see. The answer comes once WeChat has the post; it uploads it after that.",
)
object PublishPost : Capability<PublishPost.Request, Unit> {
    @Model
    data class Request(
        @Doc("The text; null for none, which needs a picture.") val content: Element? = null,
        @Doc("Paths of pictures on the phone in their order. WeChat copies them.") @Size(max = 9) val pictures: List<String> = emptyList(),
    )
}
