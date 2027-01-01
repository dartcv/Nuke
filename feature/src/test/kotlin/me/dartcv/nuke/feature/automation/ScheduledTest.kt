package me.dartcv.nuke.feature.automation

import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.capability.spec.moments.PublishPost
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.host.storage.RecordBook.Outcome
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

class ScheduledTest {
    private val scope = FakeScope().apply { showsDialogs = true }
    private val usual = Scheduled.now

    /** A Friday. */
    private var now = LocalDateTime.of(2027, 1, 1, 8, 0)
    private var account = "wxid_me"
    private val sent = ArrayList<String>()
    private var result: CapResult<Any> = CapResult.Ok(SendMessage.Response("1"))

    @Before fun install() {
        Scheduled.now = { now }
        scope.answer = { capability, request ->
            when (capability) {
                GetAccount -> CapResult.Ok(GetAccount.Response(account, null))
                ListFriends -> CapResult.Ok(ListFriends.Response(emptyList<Friend>(), 0))
                SendMessage -> result.also { sent += (request as SendMessage.Request).run { "${peer.id} ${(content as Element.Text).text}" } }
                PublishPost -> result.also { sent += ((request as PublishPost.Request).content as Element.Text).text }
                else -> error("$capability")
            }
        }
        scope.install(Scheduled)
    }

    @After fun restore() {
        Scheduled.now = usual
    }

    private fun plan(time: String, repeat: Repeat, text: String = "Hi", peer: String? = "wxid_a") {
        scope.tap(if (peer != null) Scheduled.addMessage else Scheduled.addPost)
        scope.dialogs.last().answer(1, emptyList(), text, listOfNotNull(peer))
        scope.dialogs.last().answer(1, listOf(repeat.ordinal), time)
    }

    private fun at(day: Int, hour: Int, minute: Int = 0) {
        now = LocalDateTime.of(2027, 1, day, hour, minute)
        scope.runPosted()
    }

    private fun outcomes() = RecordBook(scope.folder).all().map { it.outcome }

    @Test fun onceIsOnce() {
        plan("08:30", Repeat.ONCE)
        plan("2027-1-1 9:00", Repeat.ONCE, "Post", peer = null)
        at(1, 8, 29)
        assertEquals(emptyList<String>(), sent)
        at(1, 8, 30)
        at(1, 8, 31)
        assertEquals(listOf("wxid_a Hi"), sent)
        at(1, 9)
        at(2, 8, 30)
        assertEquals(listOf("wxid_a Hi", "Post"), sent)
        assertEquals(listOf(Outcome.DONE, Outcome.DONE), outcomes())
    }

    @Test fun aWorkdayIsNoWeekend() {
        plan("08:30", Repeat.WORKDAYS)
        for (day in 1..5) at(day, 8, 30)
        assertEquals(3, sent.size)
    }

    @Test fun whatWasMissedIsSentAtMostOnceAndNotTooLate() {
        plan("08:30", Repeat.DAILY)
        at(3, 8, 45)
        // Two days late counts as missed, and the next time is the next day.
        assertEquals(listOf(Outcome.FAILED), outcomes())
        at(4, 8, 45)
        at(4, 8, 50)
        assertEquals(listOf("wxid_a Hi"), sent)
    }

    @Test fun anUncertainEndIsNotTriedAgain() {
        result = CapResult.Err(CapError(ErrorCode.TIMEOUT, "late"))
        plan("08:30", Repeat.ONCE)
        at(1, 8, 30)
        at(1, 8, 31)
        assertEquals(1, sent.size)
        assertEquals(listOf(Outcome.UNKNOWN), outcomes())
    }

    @Test fun anotherAccountSendsNothing() {
        plan("08:30", Repeat.ONCE)
        account = "wxid_other"
        at(1, 8, 30)
        account = "wxid_me"
        assertEquals(emptyList<String>(), sent)
        at(1, 8, 40)
        assertEquals(1, sent.size)
    }

    @Test fun somethingPlannedCanBeDeleted() {
        plan("08:30", Repeat.ONCE)
        scope.tap(Scheduled.planned)
        scope.runPosted()
        scope.dialogs.last().answer(null, listOf(0))
        scope.dialogs.last().answer(1, emptyList())
        at(1, 8, 30)
        assertEquals(emptyList<String>(), sent)
    }

    @Test fun aWrongTimeIsAskedForAgain() {
        plan("7 o'clock", Repeat.ONCE)
        assertEquals("7 o'clock", scope.dialogs.last().input?.text)
        assertEquals(emptyList<Planned>(), Plan(File(scope.folder, "plan.json")).all())
    }

    @Test fun timesAreTheOnesToCome() {
        fun parse(text: String) = Plan.parseTime(text, now)?.toString()
        assertEquals("2027-01-02T07:59", parse("7:59"))
        assertEquals("2027-01-01T08:01", parse(" 8：01 "))
        assertEquals("2027-02-03T04:05", parse("2027-02-03  04:05"))
        for (text in listOf("2026-12-31 08:00", "25:00", "2027-02-30 08:00", "")) assertNull(text, parse(text))
    }
}
