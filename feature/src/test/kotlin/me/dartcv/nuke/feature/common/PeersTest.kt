package me.dartcv.nuke.feature.common

import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.feature.FakeScope
import org.junit.Assert.assertEquals
import org.junit.Test

class PeersTest {
    private val scope = FakeScope()
    private val locked = CapResult.Err(CapError(ErrorCode.UNAVAILABLE, "locked"))

    private fun friends(count: Int) {
        val all = List(count) { Friend(Peer(PeerType.FRIEND, "wxid_$it"), "Friend $it", "", null) }
        scope.answer = { _, request -> (request as ListFriends.Request).run { CapResult.Ok(ListFriends.Response(all.drop(offset).take(limit), count)) } }
    }

    @Test fun allPagesAreRead() {
        for ((count, calls) in listOf(0 to 1, 499 to 1, 500 to 2, 1201 to 3)) {
            friends(count)
            scope.asked.clear()
            val found = (scope.friendsNow() as CapResult.Ok).value
            assertEquals(List(count) { "wxid_$it" }, found.map { it.peer.id })
            assertEquals(calls, scope.asked.size)
        }
    }

    @Test fun whyThereAreNoneIsTold() {
        scope.answer = { _, _ -> locked }
        var told: CapResult<*>? = null
        scope.allGroups { told = it }
        assertEquals("not before the main thread runs it", null, told)
        scope.runPosted()
        assertEquals(locked, told)
        assertEquals(null, scope.accountNow())
        scope.answer = { _, _ -> CapResult.Ok(GetAccount.Response("wxid_me", null)) }
        assertEquals("wxid_me", scope.accountNow())
    }
}
