package me.dartcv.nuke.capability.spec.group

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Range
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Group

@CapabilitySpec(id = "group.list", risk = Risk.READ, summary = "List the group chats that the user is in.")
object ListGroups : Capability<ListGroups.Request, ListGroups.Response> {
    @Model
    data class Request(
        @Doc("Only groups with this in their name; case does not matter.") @Size(max = 64) val name: String = "",
        @Range(min = 0) val offset: Int = 0,
        @Range(min = 1, max = 500) val limit: Int = 200,
    )

    @Model
    data class Response(
        val groups: List<Group>,
        @Doc("Number of all groups that match.") val total: Int,
    )
}
