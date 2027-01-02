package me.dartcv.nuke.feature.payment

import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.capability.spec.payment.OpenRedPacket
import me.dartcv.nuke.capability.spec.payment.OpenRedPacket.State
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.query.defs.MessageQueries
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalTime

class OpenRedPacketsTest {
    @Suppress("unused", "PropertyName")
    class Message(val field_msgSvrId: Long, val field_talker: String, more: String = "", val field_isSend: Int = 0, val field_createTime: Long = 1_000_000_000_000, title: String = "Good luck") {
        val field_msgId = 100 + field_msgSvrId
        val field_type = 436207665
        val field_content = (if (field_isSend == 0 && "@chatroom" in field_talker) "wxid_x:\n" else "") +
            "<msg><appmsg><wcpayinfo><nativeurl>wxpay://c2cbizmessagehandler/hongbao/receivehongbao?sendid=s$field_msgSvrId</nativeurl><receivertitle><![CDATA[$title]]></receivertitle>$more</wcpayinfo></appmsg></msg>"
    }

    @Suppress("UNUSED_PARAMETER")
    object Table {
        @JvmStatic fun insert(message: Message): Long = 1
        @JvmStatic fun update(id: Long, message: Message, tell: Boolean) = Unit
    }

    private val insert = Table::class.java.getDeclaredMethod("insert", Message::class.java)
    private val update = Table::class.java.declaredMethods.single { it.name == "update" }
    private val scope = FakeScope(mapOf(MessageQueries.Insert to insert, MessageQueries.Update to update))
    private val opened = mutableListOf<String>()
    private val sent = mutableListOf<String>()
    private var account = "me"
    private var answer: () -> CapResult<OpenRedPacket.Response> = { CapResult.Ok(OpenRedPacket.Response(State.TAKEN, 1230)) }

    @Before fun answers() {
        OpenRedPackets.now = { 1_000_000_060_000 }
        scope.answer = { capability, request ->
            when (capability) {
                GetAccount -> CapResult.Ok(GetAccount.Response(account, null))
                OpenRedPacket -> answer().also { opened += (request as OpenRedPacket.Request).msgId }
                else -> CapResult.Ok(SendMessage.Response("1")).also { sent += (request as SendMessage.Request).toString() }
            }
        }
    }

    @After fun clock() {
        OpenRedPackets.now = System::currentTimeMillis
        OpenRedPackets.time = LocalTime::now
    }

    private fun arrive(vararg messages: Message) = messages.forEach { scope.call(insert, it) { 1L } }

    private fun run() = repeat(8) { scope.runPosted() }

    private fun outcomes() = RecordBook(scope.folder).all().map { it.outcome }

    @Test fun opensEachOnceAndNotesIt() {
        scope.install(OpenRedPackets)
        arrive(Message(1, GROUP), Message(1, GROUP), Message(2, "wxid_a"))
        assertEquals("waits first", 0, opened.size)
        run()
        assertEquals(listOf("1", "2"), opened)
        assertEquals(listOf(RecordBook.Outcome.DONE, RecordBook.Outcome.DONE), outcomes())
        assertEquals(0, sent.size)
    }

    @Test fun leavesAloneWhatTheUserDoesNotWant() {
        scope.change(OpenRedPackets.except, listOf("wxid_b"))
        scope.change(OpenRedPackets.skippedWords, listOf("TEST", " "))
        scope.change(OpenRedPackets.kinds, setOf(OpenRedPackets.Kind.GROUP, OpenRedPackets.Kind.PRIVATE))
        scope.install(OpenRedPackets)
        arrive(
            Message(1, "wxid_b"), Message(2, GROUP, title = "a test"), Message(3, GROUP, "<exclusive_recv_username>me</exclusive_recv_username>"),
            Message(4, GROUP, field_isSend = 1), Message(5, "wxid_a", field_createTime = 999_000_000_000), Message(6, "gh_a"), Message(7, "wxid_a"),
        )
        run()
        assertEquals(listOf("7"), opened)
    }

    @Test fun checksEverythingAgainBeforeOpening() {
        scope.install(OpenRedPackets)
        arrive(Message(1, GROUP))
        account = "other"
        run()
        account = "me"
        arrive(Message(2, GROUP))
        scope.change(OpenRedPackets.only, listOf("wxid_a"))
        run()
        assertEquals(0, opened.size)
    }

    @Test fun quietHoursMayGoPastMidnight() {
        scope.change(OpenRedPackets.quietHours, true)
        scope.install(OpenRedPackets)
        OpenRedPackets.time = { LocalTime.of(1, 0) }
        arrive(Message(1, GROUP))
        run()
        OpenRedPackets.time = { LocalTime.of(7, 0) }
        arrive(Message(2, GROUP))
        run()
        assertEquals(listOf("2"), opened)
        assertEquals(listOf(true, false, false), listOf(OpenRedPackets.isWithin(5, 0, 6), OpenRedPackets.isWithin(6, 0, 6), OpenRedPackets.isWithin(5, 5, 5)))
    }

    @Test fun triesAgainOnlyWhenNothingHappened() {
        answer = { CapResult.Err(CapError(ErrorCode.NOT_READY, "offline")) }
        scope.install(OpenRedPackets)
        arrive(Message(1, GROUP))
        run()
        assertEquals(listOf("1", "1", "1"), opened)
        answer = { CapResult.Err(CapError(ErrorCode.TIMEOUT, "no answer")) }
        arrive(Message(2, GROUP))
        run()
        assertEquals(4, opened.size)
        assertEquals(listOf(RecordBook.Outcome.UNKNOWN, RecordBook.Outcome.FAILED), outcomes())
    }

    @Test fun aDamagedFileCountsAsDone() {
        File(scope.folder, "taken").writeText("{")
        scope.install(OpenRedPackets)
        arrive(Message(1, GROUP))
        run()
        assertEquals(0, opened.size)
    }

    @Test fun ownPacketsOfAGroupHaveTheirIdOnceTheyAreSent() {
        scope.change(OpenRedPackets.kinds, setOf(OpenRedPackets.Kind.OWN))
        scope.install(OpenRedPackets)
        arrive(Message(0, GROUP, field_isSend = 1))
        scope.call(update, 1L, Message(8, GROUP, field_isSend = 1), true)
        scope.call(update, 1L, Message(9, "wxid_a", field_isSend = 1), true)
        run()
        assertEquals(listOf("8"), opened)
    }

    @Test fun thanksOnceAMinute() {
        scope.change(OpenRedPackets.thanks, listOf("Thanks for {amount}"))
        scope.install(OpenRedPackets)
        arrive(Message(1, GROUP), Message(2, GROUP))
        run()
        assertEquals(1, sent.size)
        assertEquals(true, "Thanks for 12.30" in sent.single())
    }

    @Test fun restsInAGroupAfterOneWasTaken() {
        var at = 1_000_000_060_000
        OpenRedPackets.now = { at }
        scope.change(OpenRedPackets.groupPauseSeconds, 60)
        scope.install(OpenRedPackets)
        arrive(Message(1, GROUP), Message(2, GROUP))
        run()
        assertEquals("also one that was waiting already", listOf("1"), opened)
        arrive(
            Message(3, GROUP), Message(4, GROUP, field_isSend = 1), Message(5, GROUP, "<exclusive_recv_username>me</exclusive_recv_username>"),
            Message(6, "2@chatroom"), Message(7, "wxid_a"), Message(8, "wxid_a"),
        )
        run()
        assertEquals("other chats and those for the user alone", listOf("1", "5", "6", "7", "8"), opened)
        at += 60_000
        arrive(Message(9, GROUP))
        run()
        assertEquals("9", opened.last())
    }

    @Test fun doesNotRestWhenThereWasNothingToTake() {
        scope.change(OpenRedPackets.groupPauseSeconds, 60)
        scope.install(OpenRedPackets)
        answer = { CapResult.Ok(OpenRedPacket.Response(State.EMPTY, 0)) }
        arrive(Message(1, GROUP), Message(2, GROUP))
        run()
        assertEquals(listOf("1", "2"), opened)
    }

    @Test fun waitsForHowTheOneBeforeEnds() {
        scope.change(OpenRedPackets.groupPauseSeconds, 60)
        scope.install(OpenRedPackets)
        arrive(Message(1, GROUP), Message(2, GROUP))
        val (first, second) = scope.posted.map { it.second }
        answer = {
            second()
            assertEquals("the second one is due, but the first is not through", 0, opened.size)
            CapResult.Ok(OpenRedPacket.Response(State.TAKEN, 1))
        }
        first()
        assertEquals(listOf("1"), opened)
    }

    private companion object {
        const val GROUP = "1@chatroom"
    }
}
