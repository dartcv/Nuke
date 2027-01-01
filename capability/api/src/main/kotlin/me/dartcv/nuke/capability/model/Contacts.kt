package me.dartcv.nuke.capability.model

import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model

/** Somebody in the user's address book, from WeChat or WeCom. The id in [peer] is also the friend's user id. */
@Model
data class Friend(
    val peer: Peer,
    @Doc("The name that WeChat shows: the user's own name for the friend, or the nickname.") val name: String,
    val nickname: String,
    @Doc("Null when WeChat has none.") val avatarUrl: String?,
)

@Model
data class Group(
    val peer: Peer,
    @Doc("The name that WeChat shows; for a group without one, those of its members.") val name: String,
    @Doc("Null when WeChat has none.") val avatarUrl: String?,
)

/** An official account that the user follows. It is no [Peer]: nothing can be sent to it. */
@Model
data class OfficialAccount(
    @Doc("The id of its conversation, which starts with gh_.") val id: String,
    @Doc("The name that WeChat shows.") val name: String,
    @Doc("Null when WeChat has none.") val avatarUrl: String?,
)

/** A conversation with a friend or in a group as the main screen lists it. */
@Model
data class Conversation(
    val peer: Peer,
    @Doc("The name that WeChat shows.") val name: String,
    @Doc("Number of unread messages.") val unread: Int,
    @Doc("Whether it stands at the top of the list.") val isPinned: Boolean,
    @Doc("Whether its new messages come without a notification.") val isMuted: Boolean,
    @Doc("When something last happened in it, in seconds since the epoch.") val time: Long,
)
