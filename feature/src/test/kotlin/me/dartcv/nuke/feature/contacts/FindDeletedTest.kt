package me.dartcv.nuke.feature.contacts

import android.app.Activity
import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.CheckFriend
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.feature.FakeScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FindDeletedTest {
    private val scope = FakeScope(InfoPages.results())
    private var friends = (1..3).map { "f$it" }
    private var user = "me"
    private val checked = ArrayList<String>()
    private var check: (String) -> CapResult<Any> = { CapResult.Ok(CheckFriend.Response(it != "f2", null)) }

    init {
        scope.front = Activity()
        scope.showsDialogs = true
        scope.answer = { capability, request ->
            when (capability) {
                GetAccount -> CapResult.Ok(GetAccount.Response(user, null))
                ListFriends -> CapResult.Ok(ListFriends.Response(friends.map { Friend(Peer(PeerType.FRIEND, it), "name of $it", "", null) }, friends.size))
                else -> check((request as CheckFriend.Request).peer.id.also { checked += it })
            }
        }
        scope.install(FindDeleted)
    }

    private fun runAll() {
        while (scope.posted.isNotEmpty()) scope.runPosted()
    }

    /** Those without a name in the dialog with the results. */
    private fun results() = scope.dialogs.last().items

    private fun start() {
        scope.tap(FindDeleted.start)
        runAll()
        scope.dialogs.last().answer(button = 1, chosen = emptyList())
    }

    @Test fun `tells who has no name and begins again after everybody`() {
        friends = friends + "4@openim"
        start()
        runAll()
        assertEquals(setOf("f1", "f2", "f3"), checked.toSet())
        assertEquals(listOf("name of f2"), results())
        checked.clear()
        check = { CapResult.Ok(CheckFriend.Response(true, null)) }
        start()
        runAll()
        assertEquals(3, checked.size)
        assertEquals(emptyList<String>(), results())
        assertTrue(scope.failures.isEmpty())
    }

    @Test fun `waits between two questions and goes on with the others later`() {
        start()
        scope.runPosted()
        scope.runPosted()
        assertEquals(1, checked.size)
        assertTrue(scope.posted.single().first in FindDeleted.PAUSE_MS)
        // The button that stops it.
        scope.dialogs.last().answer(button = 0, chosen = emptyList())
        runAll()
        assertEquals(1, checked.size)
        start()
        runAll()
        assertEquals(3, checked.toSet().size)
        assertEquals("nobody twice", 3, checked.size)
    }

    @Test fun `stops at the first refusal`() {
        check = { CapResult.Err(CapError(ErrorCode.HOST_REJECTED, "too often")) }
        start()
        runAll()
        assertEquals(1, checked.size)
        check = { CapResult.Ok(CheckFriend.Response(false, "\u64cd\u4f5c\u8fc7\u4e8e\u9891\u7e41")) }
        start()
        runAll()
        assertEquals(2, checked.size)
        assertEquals("says nothing about the friend", emptyList<String>(), results())
        user = "other"
        scope.dialogs.first().answer(button = 1, chosen = emptyList())
        runAll()
        assertEquals("another account", 2, checked.size)
    }

    @Test fun `believes nothing when nobody has a name`() {
        friends = (1..20).map { "f$it" }
        check = { CapResult.Ok(CheckFriend.Response(false, null)) }
        start()
        runAll()
        assertEquals(FindDeleted.DOUBTFUL, checked.size)
        assertEquals(emptyList<String>(), results())
    }
}
