package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.client.EventSubscription
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.mcp.CapabilityTools
import me.dartcv.nuke.mcp.EventRing
import me.dartcv.nuke.mcp.EventTools
import me.dartcv.nuke.mcp.McpPolicy
import me.dartcv.nuke.mcp.McpProtocol
import me.dartcv.nuke.mcp.McpServer
import me.dartcv.nuke.mcp.McpStore
import me.dartcv.nuke.mcp.Scope
import me.dartcv.nuke.mcp.Token
import me.dartcv.nuke.mcp.TokenSpec
import me.dartcv.nuke.mcp.ToolProvider
import me.dartcv.nuke.runtime.log.Log
import me.dartcv.nuke.ui.bridge.BridgeError
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import org.json.JSONArray
import org.json.JSONObject

/** Runs the MCP server as the user set it up, and offers the endpoints that do so. Nothing here may run on the main thread. */
internal class McpHost(
    private val store: McpStore,
    private val capabilities: CapabilityHost,
    private val safeMode: Boolean,
    moduleVersion: String,
    title: (capabilityId: String) -> String?,
    /** The uid of the account that capabilities act for now. */
    private val account: () -> String?,
    /** The module's own tools. */
    private val moduleTools: ToolProvider,
) {
    private val ring = EventRing { System.currentTimeMillis() }
    private val server = McpServer(
        store,
        McpProtocol(
            listOf(
                CapabilityTools(capabilities.dynamic, title),
                EventTools(ring, capabilities.events.associate { it.id to JSONObject(it.schema) }, policy(store, account)),
                moduleTools,
            ),
            moduleVersion,
            { token, tool, code, ms -> Log.i("mcp_call token=${token.id} tool=$tool code=$code ms=$ms") },
            { token -> OTHER_ACCOUNT.takeIf { token.account != account() } },
        ) { Log.e("mcp_tool_failed error=${it.javaClass.name}") },
    )
    private var subscriptions = emptyList<EventSubscription>()
    private var serving: Pair<Int, Boolean>? = null
    private var error: String? = null

    val endpoints: Map<String, Endpoint> = mapOf(
        "module.mcp.get" to endpoint(false) { describe() },
        "module.mcp.set" to endpoint(true, ::configure),
        "module.mcp.tokens.create" to endpoint(true) { input ->
            val spec = spec(input, TokenSpec(input.required("name")))
            val made = store.create(spec, account() ?: throw BridgeError("NOT_READY", "Log in to WeChat first; a token belongs to one account"))
            mapOf("id" to made.token.id, "secret" to made.secret)
        },
        "module.mcp.tokens.update" to endpoint(true) { input ->
            val id = input.required<String>("id")
            val old = store.tokens().firstOrNull { it.id == id } ?: throw BridgeError("NOT_FOUND", "Unknown token: $id")
            describe(store.update(id, spec(input, old.spec)))
        },
        "module.mcp.tokens.revoke" to endpoint(true) { input ->
            store.revoke(input.required("id"))
            emptyMap()
        },
        "module.mcp.tokens.revoke_all" to endpoint(true) {
            store.revokeAll()
            emptyMap()
        },
        "module.mcp.reset" to endpoint(true) {
            reset()
            describe()
        },
    )

    /** Starts, moves or stops the server, whatever the settings ask for. */
    @Synchronized
    fun apply() {
        val settings = store.settings
        val wanted = if (settings.enabled && !safeMode) settings.port to settings.lan else null
        if (wanted == serving) return
        stop()
        if (wanted == null) return
        try {
            server.start(InetAddress.getByName(if (settings.lan) "0.0.0.0" else "127.0.0.1"), settings.port, ::isLocal)
        } catch (e: IOException) {
            error = e.message ?: e.javaClass.name
            Log.e("mcp_start_failed port=${settings.port}", e)
            return
        }
        serving = wanted
        ring.open()
        subscriptions = capabilities.events.map { event -> capabilities.subscribeJson(event.id) { ring.add(event.id, it, account()) } }
        Log.i("mcp_started port=${settings.port} lan=${settings.lan}")
    }

    @Synchronized
    fun stop() {
        server.stop()
        subscriptions.forEach { it.cancel() }
        subscriptions = emptyList()
        // Messages are not kept for a server that is off.
        ring.close()
        serving = null
        error = null
    }

    /** Also after the module's data was cleared: no token survives. */
    fun reset() {
        store.reset()
        apply()
    }

    private fun endpoint(write: Boolean, run: (JSONObject) -> Map<String, Any?>) = Endpoint(write, Audience.UI_ONLY, "", "{}", run)

    private fun configure(input: JSONObject): Map<String, Any?> {
        val old = store.settings
        val destructive = input.given<JSONArray>("destructive")?.values()?.map {
            require(it in destructive()) { "Not a destructive capability: $it" }
            it as String
        }?.toSet()
        store.configure(
            old.copy(
                input.given<Boolean>("enabled") ?: old.enabled, input.given<Int>("port") ?: old.port, input.given<Boolean>("lan") ?: old.lan,
                destructive ?: old.destructive,
            ),
        )
        apply()
        return describe()
    }

    /** [old] with what [input] names. */
    private fun spec(input: JSONObject, old: TokenSpec) = TokenSpec(
        input.given<String>("name") ?: old.name,
        input.given<JSONArray>("scopes")?.values()?.mapTo(LinkedHashSet()) { name ->
            requireNotNull(Scope.entries.firstOrNull { it.name == name }) { "Unknown scope: $name" }
        } ?: old.scopes,
        input.given<JSONArray>("allow")?.let(::ids) ?: old.allow,
        input.given<JSONArray>("deny")?.let(::ids) ?: old.deny,
        // Null lifts the restriction.
        when {
            !input.has("peers") -> old.peers
            input.isNull("peers") -> null
            else -> input.required<JSONArray>("peers").values().mapTo(LinkedHashSet(), ::peer)
        },
        input.given<Boolean>("messageEvents") ?: old.messageEvents,
        input.given<Int>("callsPerMinute") ?: old.callsPerMinute,
        when {
            !input.has("expiresAt") -> old.expiresAt
            input.isNull("expiresAt") -> null
            else -> input.required<Number>("expiresAt").toLong()
        },
    )

    private fun ids(array: JSONArray): Set<String> = array.values().mapTo(LinkedHashSet()) { requireNotNull(it as? String) { "Ids are strings" } }

    private fun peer(value: Any): Peer {
        val o = requireNotNull(value as? JSONObject) { "A conversation is an object" }
        val type = requireNotNull(PeerType.entries.firstOrNull { it.name == o.opt("type") }) { "Unknown type of conversation: ${o.opt("type")}" }
        return Peer(type, o.required<String>("id").also { require(it.isNotBlank()) { "id must not be empty" } })
    }

    private fun destructive() = capabilities.contracts.filter { it.risk == Risk.DESTRUCTIVE && it.audience != Audience.UI_ONLY }.map { it.id }

    @Synchronized
    private fun describe(): Map<String, Any?> {
        val settings = store.settings
        return mapOf(
            "enabled" to settings.enabled,
            "running" to (serving != null),
            "error" to error,
            "port" to settings.port,
            "lan" to settings.lan,
            "addresses" to if (settings.lan) addresses() else emptyList(),
            "safeMode" to safeMode,
            "damaged" to store.isDamaged,
            "destructive" to destructive().map { mapOf("id" to it, "allowed" to (it in settings.destructive)) },
            "tokens" to store.tokens().map(::describe),
        )
    }

    private fun describe(token: Token): Map<String, Any?> = mapOf(
        "id" to token.id,
        "name" to token.spec.name,
        "scopes" to token.spec.scopes.map { it.name },
        "allow" to token.spec.allow.toList(),
        "deny" to token.spec.deny.toList(),
        "peers" to token.spec.peers?.map { mapOf("type" to it.type.name, "id" to it.id) },
        "messageEvents" to token.spec.messageEvents,
        "callsPerMinute" to token.spec.callsPerMinute,
        "expiresAt" to token.spec.expiresAt,
        "createdAt" to token.createdAt,
        "valid" to (store.valid(token.id) != null),
        "otherAccount" to (account()?.let { it != token.account } ?: false),
    )

    /** For the diagnostics report. */
    @Synchronized
    fun report(): Map<String, Any?> = store.settings.let {
        mapOf("enabled" to it.enabled, "running" to (serving != null), "port" to it.port, "lan" to it.lan, "tokens" to store.tokens().size)
    }

    /** Mobile data and VPNs are not the local network that the user agreed to. */
    private fun isLocal(address: InetAddress): Boolean =
        address.isLoopbackAddress || try {
            NetworkInterface.getByInetAddress(address)?.let { isLan(it.name) } == true
        } catch (_: IOException) {
            false
        }

    /** Where other devices find this one, Wi-Fi first. */
    private fun addresses(): List<String> = try {
        NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp && isLan(it.name) }.sortedBy { !it.name.startsWith("wlan") }
            .flatMap { it.inetAddresses.asSequence() }.filter { it is Inet4Address }.map { it.hostAddress!! }.toList()
    } catch (_: IOException) {
        emptyList()
    }

    companion object {
        private val LAN = listOf("wlan", "swlan", "ap", "softap", "eth", "rndis", "usb", "bt-pan")

        fun isLan(name: String): Boolean = LAN.any { name.startsWith(it) }

        private const val OTHER_ACCOUNT = "This token belongs to another account than the one that is logged in to WeChat; the user has to switch back or make a new token"

        /** A token counts only while its own [account] is the one that capabilities act for. */
        fun policy(store: McpStore, account: () -> String?) =
            McpPolicy({ id -> store.valid(id)?.takeIf { it.account == account() }?.spec }, { it in store.settings.destructive })
    }
}
