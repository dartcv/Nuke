package me.dartcv.nuke.feature.automation

import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.message.ListMessages
import me.dartcv.nuke.capability.spec.message.MessageReceived
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.common.HttpFailure
import me.dartcv.nuke.host.storage.RecordBook
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

/** The client of the AI provider, its settings and the answers in chats. */
class AiTest {
    private val scope = FakeScope()
    private val friend = Peer(PeerType.FRIEND, "wxid_a")
    private val asked = ArrayList<Triple<String, Map<String, String>, JSONObject>>()
    private var answer: () -> String = { said("Hello") }
    private val sent = ArrayList<String>()
    private var latest = listOf(message("How are you?"))

    private fun said(text: String) = """{"choices":[{"message":{"role":"assistant","content":${JSONObject.quote(text)}}}]}"""

    private fun message(text: String?, isOwn: Boolean = false, id: String = "1") =
        ListMessages.Message(id, 1, isOwn, if (isOwn) "wxid_me" else "wxid_a", text?.let { Element.Text(it) } ?: Element.Other(3))

    private fun client(key: String = "k") = AiClient("https://ai.example/v1/", "m", key) { url, headers, body ->
        asked += Triple(url, headers, JSONObject(body))
        answer()
    }

    @Before fun answers() {
        scope.answer = { capability, request ->
            when (capability) {
                GetAccount -> CapResult.Ok(GetAccount.Response("wxid_me", null))
                ListFriends -> CapResult.Ok(ListFriends.Response(emptyList<Friend>(), 0))
                ListMessages -> CapResult.Ok(ListMessages.Response(latest))
                SendMessage -> CapResult.Ok(SendMessage.Response("1")).also { sent += ((request as SendMessage.Request).content as Element.Text).text }
                else -> error("$capability")
            }
        }
    }

    @After fun forget() {
        AiAccess.client = null
    }

    @Test fun asksInTheCommonFormat() {
        answer = { said("<think>hm</think>\nHi") }
        assertEquals("Hi", client().ask(listOf(AiClient.said("user", "Hi"))).text)
        val (url, headers, body) = asked.single()
        assertEquals("https://ai.example/v1/chat/completions", url)
        assertEquals(mapOf("Authorization" to "Bearer k"), headers)
        assertEquals("m", body.getString("model"))
        assertFalse(body.has("tools"))
        client("").ask(emptyList())
        assertEquals(emptyMap<String, String>(), asked.last().second)
    }

    @Test fun readsWhatTheModelWantsDone() {
        answer = { """{"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[{"id":"c1","type":"function","function":{"name":"t","arguments":"{\"a\":1}"}}]}}]}""" }
        val result = client().ask(emptyList(), listOf(AiTool("t", "does it", """{"type":"object"}""")))
        assertEquals(listOf("", "c1", "t", """{"a":1}"""), listOf(result.text) + result.calls.single().run { listOf(id, tool, input) })
        assertEquals("t", asked.single().third.getJSONArray("tools").getJSONObject(0).getJSONObject("function").getString("name"))
    }

    @Test fun whatTheServerSaysIsNoPartOfTheMessage() {
        answer = { throw HttpFailure(401, "secret chat") }
        val failure = assertThrows(AiFailure::class.java) { client().ask(emptyList()) }
        assertEquals("secret chat", failure.detail)
        assertFalse("secret" in failure.message.orEmpty())
        answer = { throw IOException("ai.example") }
        assertFalse("example" in assertThrows(AiFailure::class.java) { client().ask(emptyList()) }.message.orEmpty())
        answer = { "[]" }
        assertThrows(AiFailure::class.java) { client().ask(emptyList()) }
    }

    @Test fun onlyTheLocalNetworkGoesWithoutEncryption() {
        for (good in listOf("https://a.example/v1", "http://192.168.1.5:11434/v1", "http://localhost:1", "http://10.0.0.1", "http://172.31.0.1", "http://[::1]:80", "http://[fd00::1]", "http://nas.local")) {
            assertTrue(good, AiClient.isSafe(good))
        }
        for (bad in listOf("http://a.example", "http://192.169.1.5", "http://10.0.0.1.example", "http://172.32.0.1", "https://u:p@a.example", "https://a.example?x=1", "ftp://10.0.0.1", "a.example", "", "http://[2001:db8::1]", "http://1.2.3")) {
            assertFalse(bad, AiClient.isSafe(bad))
        }
        assertFalse(AiClient.isKey("a\nb"))
    }

    @Test fun aKeyStaysWithItsServer() {
        scope.values[AiService.address] = "https://a.example/v1"
        scope.values[AiService.model] = "m"
        scope.values[AiService.key] = "k1"
        scope.install(AiService)
        assertEquals("a.example", AiAccess.get().host)
        scope.change(AiService.address, "https://b.example")
        assertThrows(AiFailure::class.java) { AiAccess.get() }
        scope.change(AiService.address, "https://a.example/v2")
        AiAccess.get()
        scope.change(AiService.address, "https://b.example")
        scope.change(AiService.key, "")
        scope.change(AiService.key, "k1")
        assertEquals("b.example", AiAccess.get().host)
        scope.close()
        assertNull(AiAccess.client)
        assertThrows(AiFailure::class.java) { AiAccess.get() }
    }

    private fun arrives(text: String, id: Int) =
        scope.publish(MessageReceived, MessageReceived.Payload(friend, "wxid_a", "$id", System.currentTimeMillis() / 1000 + 1, Element.Text(text))).also { scope.runPosted() }

    private fun chat() {
        scope.values[AiChat.chats] = listOf(friend.id)
        AiAccess.client = { client() }
        scope.install(AiChat)
    }

    @Test fun answersWithItsMark() {
        latest = listOf(message("How are you?"), message(null), message("[AI] Hi", isOwn = true), message("Hi"))
        scope.values[AiChat.instructions] = "Be kind"
        chat()
        arrives("How are you?", 1)
        assertEquals(listOf("[AI] Hello"), sent)
        val messages = asked.single().third.getJSONArray("messages")
        assertEquals(listOf("system", "user Hi", "assistant Hi", "user How are you?"), List(messages.length()) { i -> messages.getJSONObject(i).run { if (i == 0) getString("role") else "${getString("role")} ${getString("content")}" } })
        assertTrue(messages.getJSONObject(0).getString("content").endsWith("Be kind"))
    }

    @Test fun staysQuietForAnotherRobotAndWhenTheUserWasFaster() {
        chat()
        arrives("[AI] Hello", 1)
        latest = listOf(message("Fine", isOwn = true), message("How are you?"))
        arrives("How are you?", 2)
        assertEquals(emptyList<Any>(), asked)
        assertEquals(emptyList<String>(), sent)
    }

    @Test fun aFailureIsNotTriedAgain() {
        answer = { throw HttpFailure(500, "") }
        chat()
        arrives("How are you?", 1)
        arrives("How are you?", 1)
        assertEquals(1, asked.size)
        assertEquals(listOf(RecordBook.Outcome.FAILED), RecordBook(scope.folder).all().map { it.outcome })
        assertEquals(emptyList<String>(), sent)
    }
}
