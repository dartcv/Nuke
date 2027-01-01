package me.dartcv.nuke.capability.spec.conversation

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Range
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.model.Conversation
import me.dartcv.nuke.capability.model.Peer

@CapabilitySpec(
    id = "conversation.list", risk = Risk.READ,
    summary = "List the user's conversations with friends and in groups in the order of the main screen, without what was said in them and without hidden ones.",
)
object ListConversations : Capability<ListConversations.Request, ListConversations.Response> {
    @Model
    data class Request(
        @Doc("Only this conversation, hidden or not.") val peer: Peer? = null,
        @Doc("Only conversations with this in their name; case does not matter.") @Size(max = 64) val name: String = "",
        @Range(min = 0) val offset: Int = 0,
        @Range(min = 1, max = 500) val limit: Int = 200,
    )

    @Model
    data class Response(
        val conversations: List<Conversation>,
        @Doc("Number of all conversations that match.") val total: Int,
    )
}
