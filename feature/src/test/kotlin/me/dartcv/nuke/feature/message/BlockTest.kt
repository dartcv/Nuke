package me.dartcv.nuke.feature.message

import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.MessageQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BlockTest {
    private class Wrapped(@JvmField val text: String?, @Suppress("unused") @JvmField val isSet: Boolean = true)
    private class Received(@JvmField val type: Int, from: String, content: String?) {
        @JvmField val from = Wrapped(from)
        @JvmField val content = content?.let(::Wrapped)
    }
    private class Parcel(@JvmField val message: Received)
    object Server {
        @JvmStatic fun receive(parcel: Any): String = "stored"
    }

    private val menu = MessageMenuStandIn()
    private val receive = Server::class.java.getMethod("receive", Any::class.java)
    private val scope = FakeScope(
        menu.results + mapOf(
            MessageQueries.Receive to receive,
            MessageQueries.Received to Parcel::class.java.getField("message"),
            MessageQueries.ReceivedFrom to Received::class.java.getField("from"),
            MessageQueries.ReceivedContent to Received::class.java.getField("content"),
            MessageQueries.ReceivedType to Received::class.java.getField("type"),
        ),
    ).apply {
        showsDialogs = true
        answer = { capability, _ ->
            if (capability == GetAccount) CapResult.Ok(GetAccount.Response("wxid_me", "me")) else CapResult.Err(CapError(ErrorCode.NOT_READY, ""))
        }
    }

    private fun receive(from: String, content: String?, type: Int = 1): Any? =
        scope.call(receive, Parcel(Received(type, from, content))) { "stored" }

    @Test fun dropsTextsWithTheWords() {
        scope.values[Block.words] = listOf("Sale ", "")
        with(Block) { scope.install() }
        assertNull(receive("wxid_a", "big SALE today"))
        assertNull(receive("1@chatroom", "wxid_a:\nsale"))
        assertNull(receive("wxid_a", "<msg><appmsg><title>Sale!</title></appmsg></msg>", type = 49))
        for ((from, content, type) in listOf(
            Triple("wxid_a", "hello", 1), Triple("wxid_me", "sale", 1), Triple("1@chatroom", "wxid_me:\nsale", 1), Triple("wxid_a", "sale", 10002),
            Triple("wxid_a", "<msg><appmsg><title>sale</title><type>2000</type></appmsg></msg>", 49), Triple("wxid_a", null, 1), Triple("sale:", "x", 1),
        )) assertEquals("stored", receive(from, content, type))
        scope.values[Block.chats] = listOf("1@chatroom")
        assertEquals("stored", receive("wxid_a", "sale"))
        assertNull(receive("1@chatroom", "wxid_a:\nsale"))
    }

    @Test fun dropsWhatAMemberSendsUntilAllowedAgain() {
        with(Block) { scope.install() }
        menu.open(scope, TableMessage(1, "wxid_b:\nhi", field_talker = "1@chatroom"))
        menu.tap(scope, R.string.menu_block_member)
        scope.dialogs.last().answer(1, emptyList())
        scope.runPosted()
        assertNull(receive("1@chatroom", "wxid_b:\n<msg/>", type = 3))
        assertEquals("only in that group", "stored", receive("2@chatroom", "wxid_b:\nhi"))
        assertEquals("stored", receive("1@chatroom", "wxid_c:\nhi"))
        scope.tap(Block.people)
        assertEquals(listOf("wxid_b\n1@chatroom"), scope.dialogs.last().items)
        scope.dialogs.last().answer(1, listOf(0))
        scope.runPosted()
        assertEquals("stored", receive("1@chatroom", "wxid_b:\nhi"))
        assertEquals("not for the user's own", false, R.string.menu_block_member in menu.open(scope, TableMessage(1, "x", field_talker = "1@chatroom", field_isSend = 1)))
    }
}
