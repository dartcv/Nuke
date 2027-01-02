package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.mcp.McpPolicy
import me.dartcv.nuke.mcp.McpStore
import me.dartcv.nuke.mcp.Scope
import me.dartcv.nuke.mcp.Token
import me.dartcv.nuke.mcp.TokenSpec
import me.dartcv.nuke.query.QueryStore
import me.dartcv.nuke.ui.bridge.BridgeError
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class McpHostTest {
    private var file: String? = null
    private var uid: String? = "5"
    private val store = McpStore({ file }, { file = it }, { 0 })
    private val free = ServerSocket(0).use { it.localPort }
    private val capabilities = CapabilityHost(
        emptyList(), emptyList(), emptyList(), emptyList(), false, QueryStore(emptyList(), javaClass.classLoader!!),
        java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(me.dartcv.nuke.host.service.HostServices::class.java)) { _, _, _ -> null } as me.dartcv.nuke.host.service.HostServices,
        { error("unused") }, CapabilityThreads({ false }, { it() }), McpPolicy({ null }, { false }), { _, _, _, _ -> }, {},
    )
    private val hosts = mutableListOf<McpHost>()
    private fun host(safeMode: Boolean = false, store: McpStore = this.store) =
        McpHost(store, capabilities, safeMode, "1", { null }, { uid }, { emptyList() }).also { hosts += it }

    @After fun stop() = hosts.forEach { it.stop() }

    private fun call(host: McpHost, id: String, input: JSONObject = JSONObject()) = host.endpoints.getValue(id).run(input)
    private fun listens(port: Int) = try {
        // Linux may choose the very port as the local one, and then the socket is connected to itself.
        Socket(InetAddress.getByName("127.0.0.1"), port).use { it.localPort != port }
    } catch (_: java.io.IOException) {
        false
    }

    @Test fun offByDefaultAndSwitchedAtOnce() {
        val host = host()
        host.apply()
        assertEquals(listOf(false, false), listOf("enabled", "running").map(call(host, "module.mcp.get")::get))
        call(host, "module.mcp.set", JSONObject().put("port", free))
        assertFalse(listens(free))
        assertEquals(true, call(host, "module.mcp.set", JSONObject().put("enabled", true))["running"])
        assertTrue(listens(free))
        val other = ServerSocket(0).use { it.localPort }
        call(host, "module.mcp.set", JSONObject().put("port", other))
        assertEquals("moved", listOf(false, true), listOf(listens(free), listens(other)))
        assertEquals(false, call(host, "module.mcp.set", JSONObject().put("enabled", false))["running"])
        assertFalse(listens(other))
    }

    @Test fun safeModeKeepsItOff() {
        val host = host(safeMode = true)
        assertEquals(false, call(host, "module.mcp.set", JSONObject().put("enabled", true).put("port", free))["running"])
        assertFalse(listens(free))
    }

    @Test fun aTakenPortIsExplained() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { taken ->
            val state = call(host(), "module.mcp.set", JSONObject().put("enabled", true).put("port", taken.localPort))
            assertEquals(false, state["running"])
            assertNotNull(state["error"])
        }
    }

    @Test fun onlyLocalNetworksCount() {
        for (name in listOf("wlan0", "swlan0", "ap0", "eth0", "rndis0", "usb0")) assertTrue(name, McpHost.isLan(name))
        for (name in listOf("rmnet_data0", "ccmni1", "tun0", "ppp0", "wwan0", "v4-rmnet0", "dummy0", "p2p0")) assertFalse(name, McpHost.isLan(name))
    }

    @Test fun theReportNamesNoToken() {
        store.create(TokenSpec("secret name"))
        assertEquals(mapOf("enabled" to false, "running" to false, "port" to 8723, "lan" to false, "tokens" to 1), host().report())
    }

    @Test fun wrongSettingsChangeNothing() {
        val host = host()
        for (input in listOf(JSONObject().put("port", 80), JSONObject().put("port", "9000"), JSONObject().put("enabled", 1), JSONObject().put("destructive", JSONArray(listOf("no.such"))))) {
            assertThrows(input.toString(), IllegalArgumentException::class.java) { call(host, "module.mcp.set", input) }
        }
        assertEquals(null, file)
    }

    @Test fun tokensAreManaged() {
        val host = host()
        val made = call(
            host, "module.mcp.tokens.create",
            JSONObject("""{"name":"pc","scopes":["READ","WRITE"],"messageEvents":true,"callsPerMinute":5,"expiresAt":99,"peers":[{"type":"GROUP","id":"1"}]}"""),
        )
        val token = store.authenticate(made["secret"] as String)!!
        assertEquals(listOf(setOf(Scope.READ, Scope.WRITE), true, 5, 99L, 1), token.spec.let { listOf(it.scopes, it.messageEvents, it.callsPerMinute, it.expiresAt, it.peers!!.size) })
        val listed = JSONObject(call(host, "module.mcp.get"))
        assertFalse("shown once", listed.toString().contains((made["secret"] as String).substringAfterLast('_')))
        assertEquals("pc", listed.getJSONArray("tokens").getJSONObject(0).getString("name"))
        call(host, "module.mcp.tokens.update", JSONObject().put("id", token.id).put("name", "mac"))
        assertEquals("what is not named stays", token.spec.copy(name = "mac"), store.tokens().single().spec)
        call(host, "module.mcp.tokens.revoke", JSONObject().put("id", token.id))
        assertEquals(emptyList<Token>(), store.tokens())
        assertEquals("NOT_FOUND", assertThrows(BridgeError::class.java) { call(host, "module.mcp.tokens.update", JSONObject().put("id", "x")) }.code)
        for (bad in listOf("{}", """{"name":"a","scopes":["ROOT"]}""", """{"name":"a","peers":[{}]}""", """{"name":"a","callsPerMinute":0}""")) {
            assertThrows(bad, IllegalArgumentException::class.java) { call(host, "module.mcp.tokens.create", JSONObject(bad)) }
        }
    }

    @Test fun aTokenBelongsToAnAccount() {
        val host = host()
        val made = call(host, "module.mcp.tokens.create", JSONObject("""{"name":"pc"}"""))
        val id = made["id"] as String
        fun may() = McpHost.policy(store) { uid }.mayCall(id, "account.get", Audience.PUBLIC, Risk.READ, "{}", "{}")
        fun other() = JSONObject(call(host, "module.mcp.get")).getJSONArray("tokens").getJSONObject(0).getBoolean("otherAccount")
        assertEquals(true to false, may() to other())
        uid = "6"
        assertEquals(false to true, may() to other())
        uid = null
        assertEquals("nobody is logged in", false to false, may() to other())
        assertEquals("NOT_READY", assertThrows(BridgeError::class.java) { call(host, "module.mcp.tokens.create", JSONObject("""{"name":"pc"}""")) }.code)
        uid = "5"
        assertTrue(may())
    }

    @Test fun aDamagedFileCanBeReset() {
        file = "{"
        val host = host(store = McpStore({ file }, { file = it }, { 0 }))
        assertEquals(true, call(host, "module.mcp.get")["damaged"])
        call(host, "module.mcp.reset")
        assertEquals(false, call(host, "module.mcp.get")["damaged"])
    }

    @Test fun managementIsForTheUserOnly() {
        assertTrue(host().endpoints.values.all { it.audience == Audience.UI_ONLY })
    }

    @Test fun moduleToolsNeedTheAdminScope() {
        val endpoints = mapOf(
            "module.x.get" to Endpoint(false, Audience.ADMIN, "Gets x.", "{}") { mapOf("x" to 1) },
            "module.y.set" to Endpoint(true, Audience.ADMIN, "Sets y.", "{}") { throw IllegalArgumentException("no") },
            "module.mcp.z" to Endpoint(true, Audience.UI_ONLY, "Z.", "{}") { emptyMap() },
        )
        val tools = ModuleTools(endpoints)
        val scopes = setOf(Scope.READ, Scope.WRITE, Scope.ADMIN)
        fun names(spec: TokenSpec) = tools.tools(Token("t", spec, 0, "5")).map { it.name }
        assertEquals(emptyList<String>(), names(TokenSpec("a", Scope.entries.toSet() - Scope.ADMIN)))
        assertEquals("a refusal counts here too", listOf("module_x_get"), names(TokenSpec("a", scopes, deny = setOf("module.y.set"))))
        // Features act on the account, and their options name friends.
        assertEquals(listOf("module_x_get"), names(TokenSpec("a", scopes - Scope.WRITE)))
        assertEquals(listOf("module_y_set"), names(TokenSpec("a", scopes - Scope.READ)))
        assertEquals(emptyList<String>(), names(TokenSpec("a", setOf(Scope.ADMIN))))
        assertEquals("the module's settings are about all conversations", emptyList<String>(), names(TokenSpec("a", scopes, peers = setOf(Peer(PeerType.GROUP, "1")))))
        val all = tools.tools(Token("t", TokenSpec("a", scopes), 0, "5"))
        assertEquals(listOf(true, false), all.map { it.readOnly })
        assertEquals("{\"x\":1}", all[0].call(JSONObject()).value.toString())
        val failed = all[1].call(JSONObject())
        assertEquals(true to "INVALID_ARGUMENT", failed.isError to failed.value.getString("code"))
    }
}

private fun McpStore.create(spec: TokenSpec) = create(spec, "5")
