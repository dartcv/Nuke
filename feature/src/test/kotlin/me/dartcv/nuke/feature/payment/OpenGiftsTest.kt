package me.dartcv.nuke.feature.payment

import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.message.AddNote
import me.dartcv.nuke.capability.spec.payment.OpenGift
import me.dartcv.nuke.capability.spec.payment.OpenGift.State
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.host.storage.RecordBook.Outcome
import me.dartcv.nuke.query.defs.MessageQueries
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class OpenGiftsTest {
    @Suppress("unused", "PropertyName")
    class Message(
        val field_msgSvrId: Long, val field_talker: String = GROUP, more: String = "", status: Int = 0, kind: Int = 1, val field_isSend: Int = 0,
        val field_createTime: Long = 1_000_000_000_000, val field_type: Int = -2130706383,
    ) {
        val field_content = (if (field_isSend == 0 && "@chatroom" in field_talker) "wxid_x:\n" else "") +
            "<msg><appmsg><ecsgift><subtype>$kind</subtype>$more<gifts><gift><orderid>7</orderid><skutitle><![CDATA[A cup]]></skutitle>" +
            "<giftstatus>$status</giftstatus></gift></gifts></ecsgift></appmsg></msg>"
    }

    @Suppress("UNUSED_PARAMETER")
    object Table {
        @JvmStatic fun insert(message: Message): Long = 1
    }

    private val insert = Table::class.java.getDeclaredMethod("insert", Message::class.java)
    private val scope = FakeScope(mapOf(MessageQueries.Insert to insert))
    private val opened = mutableListOf<OpenGift.Request>()
    private var answer: CapResult<OpenGift.Response> = CapResult.Ok(OpenGift.Response(State.TAKEN, ""))

    @Before fun answers() {
        OpenGifts.now = { 1_000_000_060_000 }
        scope.answer = { capability, request ->
            when (capability) {
                GetAccount -> CapResult.Ok(GetAccount.Response("me", null))
                else -> answer.also { opened += request as OpenGift.Request }
            }
        }
    }

    @After fun clock() {
        OpenGifts.now = System::currentTimeMillis
    }

    private fun arrive(vararg messages: Message) = messages.forEach { scope.call(insert, it) { 1L } }

    private fun run() = repeat(8) { scope.runPosted() }

    private fun records() = RecordBook(scope.folder).all().map { it.title to it.outcome }

    private fun notes() = scope.calls.filter { it.capability == AddNote }.map { (it.request as AddNote.Request).peer.id }

    @Test fun opensAGiftOnceAndSaysWhereToAcceptIt() {
        scope.change(OpenGifts.delayMs, 4_000)
        scope.change(OpenGifts.randomDelayMs, 0)
        scope.install(OpenGifts)
        arrive(Message(1), Message(1), Message(2, field_type = -2113929167))
        assertEquals("waits as long as the user wants", listOf(4_000L, 5_000L), scope.posted.map { it.first })
        run()
        assertEquals(listOf(GROUP to "1", GROUP to "2"), opened.map { it.peer.id to it.msgId })
        assertEquals(List(2) { "A cup" to Outcome.DONE }, records())
        assertEquals(2 to listOf(GROUP, GROUP), scope.toasts.size to notes())
    }

    @Test fun leavesAloneWhatNobodyElseCouldTake() {
        scope.change(OpenGifts.except, listOf("2@chatroom"))
        scope.install(OpenGifts)
        arrive(
            Message(1, "wxid_a"), Message(2, field_isSend = 1), Message(3, more = "<takemethod>2</takemethod><recvusername>me</recvusername>"),
            Message(4, more = "<disable_receive>1</disable_receive>"), Message(5, status = 2), Message(6, kind = 4), Message(7, "2@chatroom"),
            Message(8, field_createTime = 900_000_000_000), Message(0), Message(9, field_type = 436207665), Message(10),
        )
        run()
        assertEquals(listOf("10"), opened.map { it.msgId })
    }

    @Test fun takesPartInDrawsUnlessTheUserDoesNotWantIt() {
        answer = CapResult.Ok(OpenGift.Response(State.JOINED, ""))
        scope.install(OpenGifts)
        arrive(Message(1, more = DRAW))
        run()
        assertEquals(listOf("A cup" to Outcome.DONE), records())
        assertEquals("nothing to accept yet", 1 to 0, scope.toasts.size to notes().size)
        scope.change(OpenGifts.draws, false)
        arrive(Message(2, more = DRAW))
        run()
        assertEquals(1, opened.size)
    }

    @Test fun saysWhyItGotNothing() {
        answer = CapResult.Ok(OpenGift.Response(State.GONE, "all taken"))
        scope.install(OpenGifts)
        arrive(Message(1))
        run()
        answer = CapResult.Err(CapError(ErrorCode.TIMEOUT, "no answer"))
        arrive(Message(2))
        run()
        assertEquals(listOf("no answer" to Outcome.UNKNOWN, "all taken" to Outcome.FAILED), RecordBook(scope.folder).all().map { it.detail to it.outcome })
        assertEquals("never asked twice", 2, opened.size)
        assertEquals(0 to 0, scope.toasts.size to notes().size)
    }

    @Test fun staysQuietWhenAsked() {
        scope.change(OpenGifts.tellTaken, false)
        scope.install(OpenGifts)
        arrive(Message(1))
        run()
        assertEquals(Triple(1, 0, 0), Triple(records().size, scope.toasts.size, notes().size))
    }

    private companion object {
        const val GROUP = "1@chatroom"
        const val DRAW = "<takemethod>1</takemethod>"
    }
}
