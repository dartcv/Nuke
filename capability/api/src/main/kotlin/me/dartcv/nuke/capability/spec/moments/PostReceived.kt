package me.dartcv.nuke.capability.spec.moments

import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Event
import me.dartcv.nuke.capability.EventSpec
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Peer

/** WeChat loads posts when Moments is opened or refreshed, and the album of a friend when that is opened. */
@EventSpec(id = "moments.received", risk = Risk.READ, summary = "WeChat loaded a post of Moments that was not on this phone and is not older than a day.")
object PostReceived : Event<PostReceived.Payload> {
    @Model
    data class Payload(
        val author: Peer,
        val postId: String,
        @Doc("Seconds since the epoch.") val time: Long,
        @Doc("WeChat's number for what is in it: 1 pictures, 2 only a text, 3 a link, 15 a video.") val kind: Int,
        @Doc("Null without a text.") val content: Element?,
    )
}
