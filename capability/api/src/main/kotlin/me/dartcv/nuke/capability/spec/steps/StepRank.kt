package me.dartcv.nuke.capability.spec.steps

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(id = "steps.rank", risk = Risk.READ, timeoutMs = 30_000, summary = "Today's ranking of the user's friends by their steps, asked from WeChat's servers.")
object StepRank : Capability<Unit, StepRank.Response> {
    @Model
    data class Response(
        @Doc("Names this ranking; there is a new one every day.") val rankId: String,
        val entries: List<Entry>,
    )

    @Model
    data class Entry(
        val peer: Peer,
        val place: Int,
        val steps: Int,
        val likes: Int,
        @Doc("Whether the user may like this entry and has not done it.") val canLike: Boolean,
    )
}
