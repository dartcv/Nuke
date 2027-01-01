package me.dartcv.nuke.capability.spec.group

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size

@CapabilitySpec(id = "group.members", risk = Risk.READ, summary = "List the members of a group chat as this phone knows them, with their roles.")
object ListGroupMembers : Capability<ListGroupMembers.Request, ListGroupMembers.Response> {
    @Model
    data class Request(@Doc("Id of the group, such as 123@chatroom.") @Size(min = 1, max = 128) val group: String)

    @Model
    data class Response(@Doc("Id of the member who owns the group; null when it is not known.") val owner: String?, val members: List<Member>)

    @Model
    data class Member(
        val id: String,
        @Doc("The name that the member has in this group only; null without one.") val nickname: String?,
        @Doc("Whether the owner has made the member an administrator.") val isAdmin: Boolean,
        @Doc("The name that the member has everywhere; null when this phone does not know it.") val name: String? = null,
        @Doc("Id of who brought the member into the group; null when WeChat does not know it, as for those who came by a code.") val inviter: String? = null,
    )
}
