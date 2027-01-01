package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.moments.LikePost
import me.dartcv.nuke.capability.spec.moments.PostReceived
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.host.storage.RecordBook.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class AutoLikeTest {
    private val friend = Peer(PeerType.FRIEND, "wxid_a")
    private val scope = FakeScope()
    private var answer: CapResult<Any> = CapResult.Ok(Unit)
    private var account = "wxid_me"

    @Before
    fun install() {
        scope.values[AutoLike.people] = listOf(friend.id)
        scope.answer = { capability, _ -> if (capability === GetAccount) CapResult.Ok(GetAccount.Response(account, null)) else answer }
        scope.install(AutoLike)
    }

    private fun receive(id: String, author: Peer = friend) = scope.publish(PostReceived, PostReceived.Payload(author, id, 1, 1, null))
    private fun runAll() = repeat(20) { scope.runPosted() }
    private val liked get() = scope.asked.filterIsInstance<LikePost.Request>().map { it.postId }
    private fun error(code: ErrorCode) = CapResult.Err(CapError(code, "no", retryable = false))

    @Test
    fun onePostAfterTheOtherAndOnlyOfChosenFriends() {
        listOf("1", "2").forEach { receive(it) }
        receive("3", Peer(PeerType.FRIEND, "wxid_b"))
        scope.runPosted()
        assertEquals("only the first one waits for its time", 1, scope.posted.size)
        assertTrue(scope.posted.single().first in 5_000..30_000)
        runAll()
        assertEquals(listOf("1", "2"), liked)
        assertEquals(listOf(Outcome.DONE, Outcome.DONE), RecordBook(scope.folder).all().map { it.outcome })
    }

    @Test
    fun aPostIsNeverLikedTwice() {
        answer = error(ErrorCode.TIMEOUT)
        receive("1")
        runAll()
        receive("1")
        runAll()
        assertEquals(listOf("1"), liked)
        assertEquals(Outcome.UNKNOWN, RecordBook(scope.folder).all().single().outcome)
        account = "wxid_other"
        receive("1")
        runAll()
        assertEquals("another account of the same phone", listOf("1", "1"), liked)
    }

    @Test
    fun whatNeverReachedWeChatMayBeDoneLater() {
        answer = error(ErrorCode.NOT_READY)
        receive("1")
        runAll()
        answer = CapResult.Ok(Unit)
        receive("1")
        runAll()
        assertEquals(listOf("1", "1"), liked)
    }

    @Test
    fun theDayHasALimit() {
        scope.values[AutoLike.most] = 2
        listOf("1", "2", "3").forEach { receive(it) }
        runAll()
        assertEquals(listOf("1", "2"), liked)
    }

    @Test
    fun aDamagedRecordEndsTheDay() {
        File(scope.folder, "done").writeText("{")
        receive("1")
        runAll()
        assertEquals(emptyList<String>(), liked)
    }

    @Test
    fun whoeverIsTakenOffTheListMeanwhileIsLeftOut() {
        receive("1")
        scope.runPosted()
        scope.values[AutoLike.people] = emptyList<String>()
        runAll()
        assertEquals(emptyList<String>(), liked)
    }
}
