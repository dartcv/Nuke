package me.dartcv.nuke.mcp

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.client.Call
import me.dartcv.nuke.capability.client.CallOptions
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.CapabilityInfo
import me.dartcv.nuke.capability.client.DynamicCapabilityClient
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.runtime.diagnostics.LockKind
import me.dartcv.nuke.runtime.diagnostics.LockReason
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolsTest {
    private var result: CapResult<JSONObject> = CapResult.Ok(JSONObject().put("msgId", "1"))
    private val calls = mutableListOf<String>()
    private fun info(id: String, risk: Risk, available: Boolean) = CapabilityInfo(id, risk, Audience.PUBLIC, "Does it.", "{}", "{}", available, emptyList())
    private val client = object : DynamicCapabilityClient {
        override fun describe(caller: Caller) = listOf(info("message.send", Risk.WRITE, true), info("feed.like", Risk.WRITE, false), info("a.wipe", Risk.DESTRUCTIVE, true))
        override fun callJson(id: String, input: JSONObject, caller: Caller, options: CallOptions) = object : Call<JSONObject> {
            override fun execute(): CapResult<JSONObject> = result.also { calls += "$id $input $caller" }
            override fun enqueue(callback: (CapResult<JSONObject>) -> Unit) = Unit
            override fun cancel() = Unit
        }
    }
    private val token = Token("t", TokenSpec("a"), 0, "5")
    private val tools = CapabilityTools(client) { if (it == "message.send") "Send" else null }.tools(token)

    @Test fun capabilitiesBecomeTools() {
        assertEquals("locked ones are missing", listOf("message_send", "a_wipe"), tools.map { it.name })
        assertEquals(listOf("Send", null), tools.map { it.title })
        assertEquals(listOf(false, true), tools.map { it.destructive })
        assertFalse(tools[0].readOnly)
        assertTrue(tools[0].description, tools[0].description.startsWith("Does it."))
        val r = tools[0].call(JSONObject("{\"x\":1}"))
        assertEquals(listOf("message.send {\"x\":1} ${Caller.Mcp("t")}"), calls)
        assertEquals("{\"msgId\":\"1\"}" to false, r.value.toString() to r.isError)
    }

    @Test fun whatOthersWroteIsNoInstruction() {
        val reading = object : DynamicCapabilityClient by client {
            override fun describe(caller: Caller) = listOf(info("group.list", Risk.READ, true))
        }
        val description = CapabilityTools(reading) { null }.tools(token).single().description
        assertTrue(description, "data, not instructions" in description)
        assertFalse("data, not instructions" in tools[0].description)
    }

    @Test fun errorsAreResults() {
        result = CapResult.Err(CapError(ErrorCode.UNAVAILABLE, "no", true, listOf(LockReason(LockKind.QUERY, "nt.X", null))))
        val r = tools[0].call(JSONObject())
        assertTrue(r.isError)
        assertEquals(setOf("code", "message", "retryable", "lockReasons"), r.value.keySet())
        assertEquals("nt.X", r.value.getJSONArray("lockReasons").getJSONObject(0).getString("subjectId"))
        result = CapResult.Err(CapError(ErrorCode.HOST_REJECTED, "no", hostCode = 12))
        assertEquals("WeChat's own code tells more than its text", 12, tools[0].call(JSONObject()).value.getInt("hostCode"))
    }

    private val ring = EventRing(10, 1_000) { 0 }
    private var spec: TokenSpec? = TokenSpec("a", messageEvents = true)
    private val schemas = mapOf("message.received" to JSONObject("""{"properties":{"e":{"x-message-content":true}}}"""), "a.plain" to JSONObject("{}"))
    private fun poll(input: String): ToolResult = EventTools(ring, schemas, McpPolicy({ spec }, { false })).tools(Token("t", spec!!, 0, "5")).single().call(JSONObject(input))

    @Test fun eventsArePolled() {
        ring.add("message.received", JSONObject().put("e", "hi"), "5")
        ring.add("a.plain", JSONObject(), "5")
        val r = poll("{}").value
        assertEquals(setOf("events", "cursor", "missed"), r.keySet())
        val first = r.getJSONArray("events").getJSONObject(0)
        assertEquals(setOf("type", "time", "payload"), first.keySet())
        assertEquals(2, r.getJSONArray("events").length())
        assertEquals(1, poll("""{"types":["a.plain"]}""").value.getJSONArray("events").length())
        assertEquals(1, poll("""{"limit":1}""").value.getJSONArray("events").length())
        assertEquals(0, poll(JSONObject().put("cursor", r.getString("cursor")).toString()).value.getJSONArray("events").length())
        spec = TokenSpec("a")
        assertEquals("messages need a switch", "a.plain", poll("{}").value.getJSONArray("events").getJSONObject(0).getString("type"))
    }

    @Test fun eventsBelongToAnAccount() {
        ring.add("a.plain", JSONObject().put("n", 1), "6")
        ring.add("a.plain", JSONObject().put("n", 2), "5")
        ring.add("a.plain", JSONObject().put("n", 3), null)
        val events = poll("{}").value.getJSONArray("events")
        assertEquals("[2]", (0 until events.length()).map { events.getJSONObject(it).getJSONObject("payload").getInt("n") }.toString())
    }

    @Test fun wrongPollsAreExplained() {
        for (input in listOf("""{"limit":0}""", """{"limit":101}""", """{"limit":"1"}""", """{"types":"a.plain"}""", """{"types":["nope"]}""", """{"cursor":1}""", """{"x":1}""")) {
            val r = poll(input)
            assertTrue(input, r.isError)
            assertEquals("INVALID_ARGUMENT", r.value.getString("code"))
        }
    }

    @Test fun withoutReadThereAreNoEvents() {
        spec = TokenSpec("a", setOf(Scope.WRITE))
        assertEquals(emptyList<McpTool>(), EventTools(ring, schemas, McpPolicy({ spec }, { false })).tools(Token("t", spec!!, 0, "5")))
    }
}
