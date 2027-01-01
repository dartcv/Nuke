package me.dartcv.nuke.capability.spec.contact

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Range
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.OfficialAccount

/** For the page to choose from. MCP clients have no use for the ids: no other capability takes them. */
@CapabilitySpec(id = "contact.list_official", risk = Risk.READ, audience = Audience.UI_ONLY, summary = "List the official accounts that the user follows.")
object ListOfficial : Capability<ListOfficial.Request, ListOfficial.Response> {
    @Model
    data class Request(
        @Range(min = 0) val offset: Int = 0,
        @Range(min = 1, max = 500) val limit: Int = 200,
    )

    @Model
    data class Response(
        val accounts: List<OfficialAccount>,
        @Doc("Number of all official accounts that the user follows.") val total: Int,
    )
}
