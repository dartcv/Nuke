package me.dartcv.nuke.feature.payment

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.message.SendMessage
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
    class Message(
        val field_msgSvrId: Long, val field_talker: String = "wxid_a", kind: Int = 1, val field_isSend: Int = 0, val field_type: Int = 419430449, from: String = "",
    ) {
        val field_createTime = 1_000_000_000_000
        val field_content = "$from<msg><appmsg><wcpayinfo><paysubtype>$kind</paysubtype></wcpayinfo></appmsg></msg>"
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

    @Test fun thanksNameTheSender() {
        val friend = Friend(Peer(PeerType.FRIEND, "wxid_a"), "The user's own name for them", "{wxid}", null)
        val member = ListGroupMembers.Member("wxid_b", "Name in the group", false, "Bea")
        val sent = ArrayList<Element>()
        scope.answer = { capability, request ->
            when (capability) {
                GetAccount -> CapResult.Ok(GetAccount.Response("me", null))
                ListFriends -> CapResult.Ok(ListFriends.Response(listOf(friend), 1))
                ListGroupMembers -> CapResult.Ok(ListGroupMembers.Response(null, listOf(member)))
                SendMessage -> CapResult.Ok(SendMessage.Response("1")).also { sent += (request as SendMessage.Request).content }
                else -> CapResult.Ok(AcceptTransfer.Response(state, 5))
            }
        }
        scope.change(AcceptTransfers.thanks, listOf("{nickname} {wxid} {amount}"))
        scope.install(AcceptTransfers)
        // Nobody on this phone knows the name of the last one.
        accepted(Message(1), Message(2, "1@chatroom", from = "wxid_b:\n"), Message(3, "2@chatroom", from = "wxid_c:\n"))
        assertEquals(listOf("{wxid} wxid_a 0.05", "Bea wxid_b 0.05", " wxid_c 0.05"), sent.map { (it as Element.Text).text })
    }

    @Test fun saysNothingWhenTheUserWasFaster() {
        state = State.ACCEPTED_BEFORE
        scope.install(AcceptTransfers)
        assertEquals(listOf("1"), accepted(Message(1)))
        assertEquals(0, scope.toasts.size + RecordBook(scope.folder).all().size)
    }
}
