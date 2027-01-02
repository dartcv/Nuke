package me.dartcv.nuke.feature.common

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.model.Group
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerListOption

private const val PAGE = 500

/** All friends, on the main thread; needs [ListFriends]. */
internal fun FeatureScope.allFriends(onResult: (CapResult<List<Friend>>) -> Unit) = background {
    val friends = friendsNow()
    post { onResult(friends) }
}

/** All group chats, on the main thread; needs [ListGroups]. */
internal fun FeatureScope.allGroups(onResult: (CapResult<List<Group>>) -> Unit) = background {
    val groups = groupsNow()
    post { onResult(groups) }
}

/** Not on the main thread; needs [ListFriends]. */
internal fun FeatureScope.friendsNow(): CapResult<List<Friend>> = allPages(ListFriends, { ListFriends.Request(offset = it, limit = PAGE) }) { it.friends }

/** Not on the main thread; needs [ListGroups]. */
internal fun FeatureScope.groupsNow(): CapResult<List<Group>> = allPages(ListGroups, { ListGroups.Request(offset = it, limit = PAGE) }) { it.groups }

/**
 * What friends and the group [peer] are called here, and its members as the group knows them, by their ids. Who is missing has no name
 * that this phone knows. Not on the main thread; needs [ListFriends], [ListGroups] and [ListGroupMembers].
 */
internal fun FeatureScope.namesIn(peer: Peer): Map<String, String> = buildMap {
    if (peer.type == PeerType.GROUP) {
        (groupsNow() as? CapResult.Ok)?.value?.firstOrNull { it.peer == peer }?.let { put(peer.id, it.name) }
        val members = caps.newCall(ListGroupMembers, ListGroupMembers.Request(peer.id)).execute() as? CapResult.Ok
        members?.value?.members?.forEach { member -> member.nickname?.let { put(member.id, it) } }
    }
    (friendsNow() as? CapResult.Ok)?.value?.forEach { friend -> putIfAbsent(friend.peer.id, friend.name) }
}

/**
 * The nickname that [id], who wrote in the chat with [peer], goes by, or in a group at least the name there; null when this phone knows
 * none. Never the user's own name for a friend, which is not meant for the friend. Not on the main thread; needs [ListFriends] and
 * [ListGroupMembers].
 */
internal fun FeatureScope.nicknameOf(id: String, peer: Peer): String? {
    if (peer.type != PeerType.GROUP) return (friendsNow() as? CapResult.Ok)?.value?.firstOrNull { it.peer.id == id }?.nickname?.ifBlank { null }
    val members = caps.newCall(ListGroupMembers, ListGroupMembers.Request(peer.id)).execute() as? CapResult.Ok
    return members?.value?.members?.firstOrNull { it.id == id }?.let { it.name ?: it.nickname }
}

private fun <Q : Any, R : Any, T> FeatureScope.allPages(capability: Capability<Q, R>, page: (Int) -> Q, itemsOf: (R) -> List<T>): CapResult<List<T>> {
    val found = ArrayList<T>()
    while (true) {
        val items = when (val result = caps.newCall(capability, page(found.size)).execute()) {
            is CapResult.Ok -> itemsOf(result.value)
            is CapResult.Err -> return result
        }
        found += items
        if (items.size < PAGE) return CapResult.Ok(found)
    }
}

/** The wxid of who is logged in, or null; needs [GetAccount]. Not on the main thread. */
internal fun FeatureScope.accountNow(): String? = (caps.newCall(GetAccount, Unit).execute() as? CapResult.Ok)?.value?.uid

/** Whether the user has chosen the conversation with this [id]: [only] is for all of them when it is empty, [except] always wins. */
internal fun FeatureScope.isListed(id: String, only: PeerListOption, except: PeerListOption): Boolean =
    id !in config[except] && config[only].let { it.isEmpty() || id in it }
