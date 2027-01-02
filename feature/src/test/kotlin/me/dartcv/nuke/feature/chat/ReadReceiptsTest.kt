package me.dartcv.nuke.feature.chat

import android.view.View
import android.widget.TextView
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.message.SendApp
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.chat.FakeChat.Views
import me.dartcv.nuke.feature.chat.FakeChat.show
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.ChatInputQueries
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadReceiptsTest {
    private object Bar {
        @JvmStatic @Suppress("UNUSED_PARAMETER") fun name(button: View, id: Int) = Unit
    }

    /** What the server was asked for. */
    private val asked = ArrayList<String>()
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/") { exchange ->
            asked += exchange.requestURI.toString()
            val answer = "{\"count\":3}".toByteArray()
            exchange.sendResponseHeaders(200, answer.size.toLong())
            exchange.responseBody.write(answer)
            exchange.close()
        }
        start()
    }
    private val endpoint = "http://localhost:${server.address.port}"
    private val scope = FakeScope(FakeChat.queries + (ChatInputQueries.NameButton to Bar::class.java.getDeclaredMethod("name", View::class.java, Int::class.javaPrimitiveType)))

    @After fun stop() = server.stop(0)

    /** Sends a message that WeChat answers with [answer], then opens the chat with it in there. */
    private fun sendAndLook(created: Long, answer: CapResult<SendApp.Response>): Int {
        scope.answer = { capability, _ -> if (capability == GetAccount) CapResult.Ok(GetAccount.Response("me", null)) else answer }
        scope.install(ReadReceipts)
        val told = with(ReadReceipts) { scope.send(endpoint, Peer(PeerType.FRIEND, "wxid_a"), "Hi", created) }
        val xml = scope.asked.filterIsInstance<SendApp.Request>().single().xml
        scope.show(TableMessage(field_type = StoredMessage.QUOTE, field_isSend = 1, field_content = xml), Views(timeTV = TextView(null)))
        return told
    }

    private fun countOf(created: Long) = "/count?wxId=me&id=${receiptId("me", "Hi", created)}"

    @Test fun whatWasSentIsAskedAbout() {
        assertEquals(R.string.feature_chat_read_receipts_sent, sendAndLook(1, CapResult.Ok(SendApp.Response("5"))))
        assertEquals(listOf("/register", countOf(1)), asked)
    }

    /** WeChat sends it later, or has done so. */
    @Test fun whatMayHaveBeenSentIsAskedAboutToo() {
        assertEquals(R.string.feature_chat_read_receipts_send_failed, sendAndLook(2, CapResult.Err(CapError(ErrorCode.TIMEOUT, "no answer"))))
        assertEquals(listOf("/register", countOf(2)), asked)
    }

    @Test fun whatWasRefusedIsForgotten() {
        assertEquals(R.string.feature_chat_read_receipts_send_failed, sendAndLook(3, CapResult.Err(CapError(ErrorCode.HOST_REJECTED, "refused"))))
        assertEquals(listOf("/register"), asked)
    }

    @Test fun endpointKeepsOnlyPlainHttpBase() {
        assertEquals("https://rr.example/base", normalizeEndpoint("https://rr.example/base/"))
        assertNull(normalizeEndpoint("ftp://rr.example"))
        assertNull(normalizeEndpoint("https://user:pass@rr.example"))
        assertNull(normalizeEndpoint("https://rr.example/?x=1"))
        assertNull(normalizeEndpoint(""))
        assertNull(normalizeEndpoint("https://rr.example/a b"))
    }

    @Test fun idIsStableAndHex() {
        val first = receiptId("wxid_a", "hello", 1700000000000L)
        assertEquals(first, receiptId("wxid_a", "hello", 1700000000000L))
        assertEquals(64, first.length)
        assertTrue(first.all { it in "0123456789abcdef" })
        assertTrue(first != receiptId("wxid_a", "hello", 1700000000001L))
    }
}
