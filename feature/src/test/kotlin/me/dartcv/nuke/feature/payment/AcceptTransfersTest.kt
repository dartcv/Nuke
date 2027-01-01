package me.dartcv.nuke.feature.payment

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.payment.AcceptTransfer
import me.dartcv.nuke.capability.spec.payment.AcceptTransfer.State
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.query.defs.MessageQueries
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class AcceptTransfersTest {
    @Suppress("unused", "PropertyName")
    class Message(val field_msgSvrId: Long, val field_talker: String = "wxid_a", kind: Int = 1, val field_isSend: Int = 0, val field_type: Int = 419430449) {
        val field_createTime = 1_000_000_000_000
        val field_content = "<msg><appmsg><wcpayinfo><paysubtype>$kind</paysubtype></wcpayinfo></appmsg></msg>"
    }

    object Table {
        @Suppress("UNUSED_PARAMETER")
        @JvmStatic fun insert(message: Message): Long = 1
    }

    private val insert = Table::class.java.getDeclaredMethod("insert", Message::class.java)
    private val scope = FakeScope(mapOf(MessageQueries.Insert to insert))
    private var state = State.ACCEPTED

    @Before fun answers() {
        AcceptTransfers.now = { 1_000_000_060_000 }
        scope.answer = { capability, _ ->
            if (capability == GetAccount) CapResult.Ok(GetAccount.Response("me", null)) else CapResult.Ok(AcceptTransfer.Response(state, 5))
        }
    }

    @After fun clock() = Unit.also { AcceptTransfers.now = System::currentTimeMillis }

    private fun accepted(vararg messages: Message): List<String> {
        messages.forEach { scope.call(insert, it) { 1L } }
        repeat(4) { scope.runPosted() }
        return scope.asked.filterIsInstance<AcceptTransfer.Request>().map { it.msgId }
    }

    @Test fun acceptsOffersFromThoseTheUserChose() {
        scope.change(AcceptTransfers.except, listOf("wxid_b"))
        scope.install(AcceptTransfers)
        val messages = arrayOf(Message(1), Message(2, kind = 3), Message(3, field_isSend = 1), Message(4, "wxid_b"), Message(5, field_type = 49), Message(0), Message(1))
        assertEquals(listOf("1"), accepted(*messages))
        assertEquals(listOf(RecordBook.Outcome.DONE), RecordBook(scope.folder).all().map { it.outcome })
        assertEquals(true, scope.toasts.single().endsWith("0.05"))
    }

    @Test fun saysNothingWhenTheUserWasFaster() {
        state = State.ACCEPTED_BEFORE
        scope.install(AcceptTransfers)
        assertEquals(listOf("1"), accepted(Message(1)))
        assertEquals(0, scope.toasts.size + RecordBook(scope.folder).all().size)
    }
}
