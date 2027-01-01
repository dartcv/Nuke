package me.dartcv.nuke.mcp

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class McpProtocolTest {
    private val token = Token("t", TokenSpec("a"), 0, "5")
    private var answer: (JSONObject) -> ToolResult = { ToolResult(JSONObject().put("echo", it), false) }
    private fun tool(name: String) = McpTool(name, "Title", "Does $name.", JSONObject("""{"type":"object"}"""), JSONObject("""{"type":"object"}"""), true, false) { answer(it) }
    private val protocol = McpProtocol(listOf(ToolProvider { listOf(tool("b_two")) }, ToolProvider { listOf(tool("a_one")) }), "1.0", { t, name, code, ms -> log += "${t.id} $name $code ${ms >= 0}" }) { problems += it }
    private val problems = mutableListOf<Throwable>()
    private val log = mutableListOf<String>()

    private fun raw(body: String, vararg headers: Pair<String, String>) = protocol.handle(token, headers.toMap(), body)
    private fun old(method: String, params: String = "{}", version: String = "2025-11-25") =
        raw("""{"jsonrpc":"2.0","id":1,"method":"$method","params":$params}""", "mcp-protocol-version" to version)
    private fun new(method: String, params: String = "", version: String = MODERN, headers: Map<String, String> = emptyMap()): McpResponse {
        val meta = """"_meta":{"io.modelcontextprotocol/protocolVersion":"$version","io.modelcontextprotocol/clientCapabilities":{}}"""
        val base = mapOf("mcp-protocol-version" to version, "mcp-method" to method)
        return protocol.handle(token, base + headers, """{"jsonrpc":"2.0","id":"q","method":"$method","params":{$params$meta}}""")
    }
    private val McpResponse.json get() = JSONObject(body!!)
    private val McpResponse.result get() = json.getJSONObject("result")
    private val McpResponse.code get() = json.getJSONObject("error").getInt("code")
    private fun failed(r: McpResponse) = r.status to r.code

    @Test fun olderClientsShakeHands() {
        for ((asked, given) in listOf("2025-06-18" to "2025-06-18", "2025-11-25" to "2025-11-25", "2024-11-05" to "2025-11-25", MODERN to "2025-11-25")) {
            val r = raw("""{"jsonrpc":"2.0","id":0,"method":"initialize","params":{"protocolVersion":"$asked","capabilities":{},"clientInfo":{"name":"c","version":"1"}}}""")
            assertEquals(200, r.status)
            assertEquals(given, r.result.getString("protocolVersion"))
            assertTrue(r.result.getJSONObject("capabilities").has("tools"))
            assertEquals("nuke", r.result.getJSONObject("serverInfo").getString("name"))
            assertEquals(0, r.json.getInt("id"))
        }
        val done = raw("""{"jsonrpc":"2.0","method":"notifications/initialized"}""", "mcp-protocol-version" to "2025-11-25")
        assertEquals(202, done.status)
        assertNull(done.body)
        assertEquals(0, old("ping").result.length())
        assertEquals(200 to -32602, failed(old("initialize")))
    }

    @Test fun olderClientsNameTheirVersion() {
        assertEquals(400 to -32022, failed(old("tools/list", version = "2025-03-26")))
        val none = raw("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""")
        assertEquals(400 to -32022, failed(none))
        assertEquals(200 to -32601, failed(old("resources/list")))
    }

    @Test fun aTokenThatIsRefusedHearsWhy() {
        val refusing = McpProtocol(listOf(ToolProvider { listOf(tool("a_one")) }), "1.0", refusal = { "of ${it.account}" }) {}
        fun ask(method: String, params: String) = refusing.handle(token, mapOf("mcp-protocol-version" to "2025-11-25"), """{"jsonrpc":"2.0","id":1,"method":"$method","params":$params}""")
        for (r in listOf(ask("tools/list", "{}"), ask("tools/call", """{"name":"a_one"}"""))) {
            assertEquals(200 to -32600, failed(r))
            assertEquals("of 5", r.json.getJSONObject("error").getString("message"))
        }
        assertEquals("a connection may stay", 0, ask("ping", "{}").result.length())
    }

    @Test fun toolsAreListedInOrder() {
        for (r in listOf(old("tools/list"), new("tools/list"))) {
            val tools = r.result.getJSONArray("tools")
            assertEquals(listOf("a_one", "b_two"), (0 until tools.length()).map { tools.getJSONObject(it).getString("name") })
            val t = tools.getJSONObject(0)
            assertEquals(setOf("name", "title", "description", "inputSchema", "outputSchema", "annotations"), t.keySet())
            assertEquals("""{"destructiveHint":false,"readOnlyHint":true}""", t.getJSONObject("annotations").let { a -> JSONObject().put("destructiveHint", a.get("destructiveHint")).put("readOnlyHint", a.get("readOnlyHint")) }.toString())
        }
        assertEquals(200 to -32602, failed(old("tools/list", """{"cursor":"x"}""")))
    }

    @Test fun newClientsNeedNoHandshake() {
        val d = new("server/discover").result
        assertEquals("complete", d.getString("resultType"))
        assertEquals(MODERN, d.getJSONArray("supportedVersions").getString(0))
        assertEquals("private", d.getString("cacheScope"))
        assertTrue(d.getInt("ttlMs") >= 0)
        assertEquals("nuke", d.getJSONObject("_meta").getJSONObject("io.modelcontextprotocol/serverInfo").getString("name"))
        val list = new("tools/list").result
        assertEquals(listOf("complete", "private"), listOf(list.getString("resultType"), list.getString("cacheScope")))
        val call = new("tools/call", """"name":"a_one","arguments":{"x":1},""", headers = mapOf("mcp-name" to "a_one")).result
        assertEquals("complete", call.getString("resultType"))
        assertFalse(call.getBoolean("isError"))
        assertEquals("""{"echo":{"x":1}}""", call.getJSONObject("structuredContent").toString())
        assertEquals("""{"echo":{"x":1}}""", call.getJSONArray("content").getJSONObject(0).getString("text"))
    }

    @Test fun headersMustAgreeWithTheBody() {
        val mismatch = 400 to -32020
        assertEquals(mismatch, failed(new("tools/list", headers = mapOf("mcp-method" to "tools/call"))))
        assertEquals(mismatch, failed(new("tools/list", headers = mapOf("mcp-protocol-version" to "2025-11-25"))))
        assertEquals(mismatch, failed(new("tools/call", """"name":"a_one",""")))
        assertEquals(mismatch, failed(new("tools/call", """"name":"a_one",""", headers = mapOf("mcp-name" to "b_two"))))
        val r = raw("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""", "mcp-protocol-version" to MODERN, "mcp-method" to "tools/list")
        assertEquals("the body lacks its _meta", 400 to -32602, failed(r))
        val unknown = new("tools/list", version = "2099-01-01")
        assertEquals(400 to -32022, failed(unknown))
        val data = unknown.json.getJSONObject("error").getJSONObject("data")
        assertEquals("2099-01-01", data.getString("requested"))
        assertEquals(3, data.getJSONArray("supported").length())
        assertEquals(404 to -32601, failed(new("ping")))
        assertEquals(404 to -32601, failed(new("initialize")))
    }

    @Test fun brokenMessages() {
        assertEquals(400 to -32700, failed(raw("{")))
        assertTrue(raw("{").json.isNull("id"))
        for (body in listOf("[]", "{}", """{"jsonrpc":"1.0","id":1,"method":"ping"}""", """{"jsonrpc":"2.0","id":{},"method":"ping"}""", """{"jsonrpc":"2.0","id":null,"method":"ping"}""", """{"jsonrpc":"2.0","id":1,"method":"ping","params":[]}""")) {
            assertEquals(body, 400 to -32600, failed(raw(body, "mcp-protocol-version" to "2025-11-25")))
        }
        assertEquals("an answer nobody asked for", 202, raw("""{"jsonrpc":"2.0","id":1,"result":{}}""").status)
    }

    @Test fun callsThatFail() {
        assertEquals(200 to -32602, failed(old("tools/call", """{"name":"nope"}""")))
        assertEquals(200 to -32602, failed(old("tools/call", """{"name":1}""")))
        assertEquals(200 to -32602, failed(old("tools/call", """{"name":"a_one","arguments":[]}""")))
        answer = { ToolResult(JSONObject().put("code", "FORBIDDEN"), true) }
        val refused = old("tools/call", """{"name":"a_one"}""").result
        assertTrue(refused.getBoolean("isError"))
        assertEquals("FORBIDDEN", refused.getJSONObject("structuredContent").getString("code"))
        answer = { error("uid 12345 broke it") }
        val crashed = old("tools/call", """{"name":"a_one"}""")
        assertEquals(200 to -32603, failed(crashed))
        assertFalse(crashed.body!!.contains("12345"))
        assertEquals(1, problems.size)
        answer = { ToolResult(JSONObject(), false) }
        old("tools/call", """{"name":"a_one"}""")
        assertEquals("unknown tools are not logged by name", listOf("t a_one FORBIDDEN true", "t a_one INTERNAL true", "t a_one OK true"), log)
    }

    @Test fun answersHaveALimit() {
        answer = { ToolResult(JSONObject().put("t", "x".repeat(100_000)), false) }
        val large = old("tools/call", """{"name":"a_one"}""")
        assertTrue("the text is not sent twice", large.body!!.length < 110_000)
        assertEquals(100_000, large.result.getJSONObject("structuredContent").getString("t").length)
        answer = { ToolResult(JSONObject().put("t", "\u4e2d".repeat(400_000)), false) }
        val huge = old("tools/call", """{"name":"a_one"}""").result
        assertTrue(huge.getBoolean("isError"))
        assertEquals("RESULT_TOO_LARGE", huge.getJSONObject("structuredContent").getString("code"))
    }

    private companion object {
        const val MODERN = "2026-07-28"
    }
}
