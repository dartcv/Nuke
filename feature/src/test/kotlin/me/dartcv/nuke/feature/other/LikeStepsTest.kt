package me.dartcv.nuke.feature.other

import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.steps.StepLike
import me.dartcv.nuke.capability.spec.steps.StepRank
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.host.storage.RecordBook
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

class LikeStepsTest {
    private val liked = mutableListOf<String>()
    private var account = "me"
    private var refusal: CapError? = null
    private val scope = FakeScope(emptyMap())
    private var time = LocalDateTime.of(2026, 5, 1, 22, 5)

    private fun entry(uid: String, steps: Int, canLike: Boolean = true) = StepRank.Entry(Peer(PeerType.FRIEND, uid), 1, steps, 0, canLike)

    @Before fun answers() {
        LikeSteps.now = { time }
        scope.answer = { capability, request ->
            when (capability) {
                GetAccount -> CapResult.Ok(GetAccount.Response(account, null))
                StepRank -> CapResult.Ok(StepRank.Response("r", listOf(entry("a", 9000), entry("b", 50), entry("c", 7000, canLike = false), entry("d", 6000), entry("e", 5000))))
                else -> refusal?.let { CapResult.Err(it) } ?: CapResult.Ok(Unit).also { liked += (request as StepLike.Request).peer.id }
            }
        }
    }

    @After fun clock() = Unit.also { LikeSteps.now = LocalDateTime::now }

    private fun run(rounds: Int = 6) = repeat(rounds) { scope.runPosted() }

    private fun records() = RecordBook(scope.folder).all().map { it.outcome }

    @Test fun onceADayInTheEvening() {
        scope.change(LikeSteps.atLeast, 100)
        scope.change(LikeSteps.except, listOf("e"))
        time = time.withHour(21)
        scope.install(LikeSteps)
        run()
        assertEquals("too early", emptyList<String>(), liked)
        time = time.withHour(22)
        run()
        run()
        assertEquals(listOf("a", "d"), liked)
        assertEquals(listOf(RecordBook.Outcome.DONE), records())
        time = time.plusDays(1)
        run()
        assertEquals(listOf("a", "d", "a", "d"), liked)
    }

    @Test fun itStopsWhenTheAccountChangesOrTheServerRefuses() {
        scope.change(LikeSteps.only, listOf("a", "d", "e"))
        scope.install(LikeSteps)
        scope.runPosted()
        scope.runPosted()
        account = "other"
        run()
        assertEquals(listOf("a"), liked)
        account = "me"
        refusal = CapError(ErrorCode.HOST_REJECTED, "too often")
        time = time.plusDays(1)
        run()
        assertEquals(listOf(RecordBook.Outcome.FAILED, RecordBook.Outcome.DONE), records())
        refusal = null
        run()
        assertEquals("not again on that day", listOf("a"), liked)
    }

    @Test fun aFileThatCannotBeReadCountsAsDone() {
        File(scope.folder, "done").writeText("{")
        scope.install(LikeSteps)
        run()
        assertEquals(emptyList<String>(), liked)
    }
}
