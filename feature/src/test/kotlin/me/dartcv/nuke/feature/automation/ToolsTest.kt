package me.dartcv.nuke.feature.automation

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.codec.DecodeException
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.capability.spec.message.ListMessages
import me.dartcv.nuke.capability.spec.message.MessageReceived
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.FakeScope
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** What a model and a script may do with capabilities. */
class ToolsTest {
    private val scope = FakeScope().apply { showsDialogs = true }
    private val friend = Peer(PeerType.FRIEND, "wxid_a")
    private val sent = ArrayList<String>()
    private var account = "wxid_me"

    @Before fun answers() {
        scope.answer = { capability, request ->
            when (capability) {
                GetAccount -> CapResult.Ok(GetAccount.Response(account, null))
                ListFriends -> CapResult.Ok(ListFriends.Response(listOf(Friend(friend, "Al", "Al", null)), 1))
                ListGroups -> CapResult.Ok(ListGroups.Response(emptyList(), 0))
                ListMessages -> CapResult.Ok(ListMessages.Response(listOf(ListMessages.Message("1", 1, false, "wxid_a", Element.Text("secret")))))
                SendMessage -> CapResult.Ok(SendMessage.Response("9")).also { sent += (request as SendMessage.Request).run { "${peer.id} ${(content as Element.Text).text}" } }
                else -> error("$capability")
            }
        }
    }

    @After fun forget() {
        AiAccess.client = null
    }

    private fun peer(id: String) = """{"type":"FRIEND","id":"$id"}"""
    private fun sending(id: String, text: String = "Hi") = """{"peer":${peer(id)},"content":{"type":"text","text":"$text"}}"""

    @Test fun noToolDoesWhatCannotBePutRight() {
        for (tool in Tool.entries) {
            assertTrue(tool.id, tool.contract.risk != Risk.DESTRUCTIVE && tool.contract.audience == Audience.PUBLIC)
            assertTrue(tool.id, tool.id.matches(Regex("[a-z_]{1,64}")))
        }
    }

    @Test fun aToolKnowsItsConversation() {
        assertEquals("wxid_a", Tool.SEND_MESSAGE.prepare(JSONObject(sending("wxid_a"))).conversation)
        assertEquals("1@chatroom", Tool.GROUP_MEMBERS.prepare(JSONObject("""{"group":"1@chatroom"}""")).conversation)
        assertThrows(DecodeException::class.java) { Tool.MARK_READ.prepare(JSONObject()) }
        assertThrows(DecodeException::class.java) { Tool.MARK_READ.prepare(JSONObject("""{"peer":null}""")) }
        assertThrows(DecodeException::class.java) { Tool.SEND_MESSAGE.prepare(JSONObject("""{"peer":"wxid_a"}""")) }
    }

    // The assistant

    private val asked = ArrayList<JSONArray>()

    /** The model answers with these, one after the other: a text, or the name of a tool and its input. */
    private fun talk(vararg answers: Any) {
        val left = ArrayDeque(answers.toList())
        AiAccess.client = {
            AiClient("https://ai.example", "m", "") { _, _, body ->
                asked += JSONObject(body).getJSONArray("messages")
                val message = JSONObject().put("role", "assistant")
                when (val next = left.removeFirst()) {
                    is Pair<*, *> -> message.put("content", JSONObject.NULL).put("tool_calls", JSONArray().put(JSONObject().put("id", "c").put("function", JSONObject().put("name", next.first).put("arguments", next.second))))
                    else -> message.put("content", next)
                }
                JSONObject().put("choices", JSONArray().put(JSONObject().put("message", message))).toString()
            }
        }
    }

    private fun ask(question: String) {
        with(Agent) { scope.ask() }
        scope.dialogs.last().answer(1, emptyList(), question)
        scope.runPosted()
    }

    private fun lastResult() = asked.last().let { it.getJSONObject(it.length() - 1).getString("content") }

    @Test fun aChangeNeedsAYes() {
        scope.values[Agent.tools] = setOf(Tool.SEND_MESSAGE)
        talk("send_message" to sending("wxid_a"), "Done", "send_message" to sending("wxid_a", "Again"), "Not done")
        ask("Say hi to Al")
        assertEquals(emptyList<String>(), sent)
        assertTrue(scope.dialogs.last().text, "Al (wxid_a)" in scope.dialogs.last().text && "Hi" in scope.dialogs.last().text)
        scope.dialogs.last().answer(1, emptyList())
        scope.runPosted()
        assertEquals(listOf("wxid_a Hi"), sent)
        assertEquals("Done", scope.dialogs.last().text)
        scope.dialogs.last().answer(1, emptyList(), "Again")
        scope.runPosted()
        scope.dialogs.last().answer(0, emptyList())
        scope.runPosted()
        assertEquals(1, sent.size)
        assertTrue(lastResult(), "refused" in lastResult())
    }

    @Test fun onlyWhatIsTickedAndOnlyChosenConversations() {
        scope.values[Agent.tools] = setOf(Tool.LIST_MESSAGES)
        scope.values[Agent.chats] = listOf("wxid_b")
        talk("list_messages" to """{"peer":${peer("wxid_a")}}""", "send_message" to sending("wxid_a"), "list_messages" to """{"peer":${peer("wxid_b")}}""", "End")
        ask("What does Al say?")
        val results = asked.last().let { all -> List(all.length(), all::getJSONObject).filter { it.getString("role") == "tool" }.map { it.getString("content") } }
        assertEquals(listOf(true, true, false), results.map { it.startsWith("Error") })
        assertTrue("secret" in results.last())
        assertEquals(emptyList<String>(), sent)
    }

    @Test fun theStepsEnd() {
        scope.values[Agent.tools] = setOf(Tool.LIST_FRIENDS)
        scope.values[Agent.steps] = 2
        talk("list_friends" to "{}", "list_friends" to "", "list_friends" to "{}")
        ask("Loop")
        assertEquals(2, asked.size)
        assertTrue(scope.dialogs.last().input != null)
    }

    // Scripts

    private class Box(val said: (Long, String) -> Unit, val gone: () -> Unit) : ScriptBox {
        val running = HashMap<Long, String>()
        val told = ArrayList<Pair<Long, JSONObject>>()
        var isClosed = false
        override fun start(id: Long, code: String) = Unit.also { running[id] = code }
        override fun stop(id: Long) = Unit.also { running -= id }
        override fun tell(id: Long, message: JSONObject) = Unit.also { told += id to message }
        override fun close() = Unit.also { isClosed = true }
    }

    private var box: Box? = null
    private val book by lazy { ScriptBook(File(scope.folder, "scripts.json")) }

    private fun scripts(vararg all: Script): Box? {
        all.forEach(book::put)
        with(Scripts) { scope.installWith { said, gone -> Box(said, gone).also { box = it } } }
        settle()
        return box
    }

    private fun settle() = repeat(3) { scope.runPosted() }
    private fun script(id: Long, vararg tools: Tool, chats: List<String> = listOf("wxid_a"), isOn: Boolean = true) = Script(id, "s$id", "code$id", chats, tools.toSet(), isOn)
    private fun Box.calls(id: Long, tool: String, input: String): JSONObject {
        said(id, """{"kind":"call","call":7,"tool":"$tool","input":$input}""")
        settle()
        return told.last().second
    }

    private fun arrives(peer: Peer) = scope.publish(MessageReceived, MessageReceived.Payload(peer, peer.id, "1", 1, Element.Text("Hello"))).also { settle() }

    @Test fun withoutScriptsThereIsNoBox() {
        assertEquals(null, scripts(script(1, isOn = false)))
    }

    @Test fun aScriptHearsOnlyItsConversations() {
        val box = scripts(script(1), script(2, chats = listOf("wxid_b")))!!
        arrives(friend)
        val (id, message) = box.told.single()
        assertEquals(1L, id)
        assertEquals("Hello", message.getJSONObject("message").getString("text"))
        arrives(Peer(PeerType.FRIEND, "wxid_c"))
        assertEquals(1, box.told.size)
    }

    @Test fun aScriptMayDoOnlyWhatIsTickedWhereItIsChosen() {
        val box = scripts(script(1, Tool.SEND_MESSAGE), script(2))!!
        assertEquals("9", box.calls(1, "send_message", sending("wxid_a")).getJSONObject("result").getString("msgId"))
        for (answer in listOf(
            box.calls(1, "send_message", sending("wxid_b")), box.calls(2, "send_message", sending("wxid_a")), box.calls(1, "list_messages", """{"peer":${peer("wxid_a")}}"""),
            box.calls(1, "delete", "{}"), box.calls(1, "send_message", "{}"), box.calls(5, "send_message", sending("wxid_a")),
        )) assertFalse(answer.isNull("error"))
        assertEquals(listOf("wxid_a Hi"), sent)
    }

    @Test fun changesWaitAndHaveALimit() {
        scope.values[Scripts.perHour] = 2
        val box = scripts(script(1, Tool.SEND_MESSAGE))!!
        box.said(1, """{"kind":"call","call":1,"tool":"send_message","input":${sending("wxid_a")}}""")
        assertEquals(emptyList<String>(), sent)
        assertTrue(scope.posted.single().first >= 1_500)
        account = "wxid_other"
        settle()
        assertEquals(emptyList<String>(), sent)
        account = "wxid_me"
        repeat(3) { box.calls(1, "send_message", sending("wxid_a")) }
        assertEquals(1, sent.size)
    }

    @Test fun aScriptCannotAskWithoutEnd() {
        val box = scripts(script(1, Tool.SEND_MESSAGE))!!
        repeat(30) { box.said(1, """{"kind":"call","call":$it,"tool":"send_message","input":${sending("wxid_a")}}""") }
        box.said(1, "no json")
        settle()
        assertEquals(20, sent.size)
    }

    @Test fun theUserTurnsAScriptOff() {
        val box = scripts(script(1))!!
        scope.tap(Scripts.manage)
        settle()
        scope.dialogs.last().answer(null, listOf(0))
        scope.dialogs.last().answer(null, listOf(0))
        settle()
        assertEquals(emptyMap<Long, String>(), box.running)
        assertTrue(box.isClosed)
        assertFalse(book.all().single().isOn)
    }

    @Test fun afterACrashNothingRuns() {
        val box = scripts(script(1, Tool.SEND_MESSAGE))!!
        box.gone()
        assertTrue(box.isClosed)
        box.sends()
        assertEquals(emptyList<String>(), sent)
    }

    private fun Box.sends() {
        said(1, """{"kind":"call","call":1,"tool":"send_message","input":${sending("wxid_a")}}""")
        settle()
    }

    @Test fun aNewScriptGoesThroughThreeQuestions() {
        scripts()
        scope.tap(Scripts.add)
        scope.dialogs.last().answer(1, emptyList(), "// Echo\nnuke.onMessage(f)")
        scope.dialogs.last().answer(2, emptyList(), picked = listOf("wxid_a"))
        scope.dialogs.last().answer(2, listOf(Tool.SEND_MESSAGE.ordinal))
        settle()
        assertEquals(Script(1, "Echo", "// Echo\nnuke.onMessage(f)", listOf("wxid_a"), setOf(Tool.SEND_MESSAGE), true), book.all().single())
        assertEquals(setOf(1L), box?.running?.keys)
    }
}
