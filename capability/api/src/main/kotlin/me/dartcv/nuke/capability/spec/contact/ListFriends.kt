package me.dartcv.nuke.capability.spec.contact

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Range
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Friend

@CapabilitySpec(id = "contact.list_friends", risk = Risk.READ, summary = "List the user's friends: the people in the address book, without official accounts and blocked ones.")
object ListFriends : Capability<ListFriends.Request, ListFriends.Response> {
    @Model
    data class Request(
        @Doc("Only friends with this in their name or nickname; case does not matter.") @Size(max = 64) val name: String = "",
        @Range(min = 0) val offset: Int = 0,
        @Range(min = 1, max = 500) val limit: Int = 200,
    )

    @Model
    data class Response(
        val friends: List<Friend>,
        @Doc("Number of all friends that match.") val total: Int,
    )
}
