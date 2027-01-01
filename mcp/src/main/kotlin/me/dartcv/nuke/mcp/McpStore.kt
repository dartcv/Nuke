package me.dartcv.nuke.mcp

import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/**
 * The server's settings and tokens, kept apart from the module's configuration so that an export or import never carries
 * them. Any thread. [write] replaces the file as a whole or throws.
 */
class McpStore(read: () -> String?, private val write: (String) -> Unit, private val now: () -> Long) {
    private class Entry(val token: Token, val salt: ByteArray, val hash: ByteArray)
    private class State(val settings: McpSettings, val entries: List<Entry>)

    class Created(val token: Token, /** Shown once. */ val secret: String)

    private val random = SecureRandom()

    // Revoked although the file could not be written.
    private val revoked = HashSet<String>()

    /** The file exists but cannot be read: nobody gets in, and nothing is written before [reset]. */
    @Volatile var isDamaged = false
        private set

    @Volatile private var state: State = try {
        read()?.let(::parse) ?: State(McpSettings(), emptyList())
    } catch (_: Exception) {
        isDamaged = true
        State(McpSettings(), emptyList())
    }

    val settings: McpSettings get() = state.settings

    fun tokens(): List<Token> = state.entries.map { it.token }

    /** The token [id], unless it is revoked or has expired. */
    @Synchronized
    fun valid(id: String): Token? = state.entries.firstOrNull { it.token.id == id }?.token?.takeIf(::isValid)

    /** The token with this [secret], unless it is revoked or has expired. */
    fun authenticate(secret: String): Token? {
        val parts = secret.split('_')
        if (parts.size != 3 || parts[0] != PREFIX) return null
        val entry = state.entries.firstOrNull { it.token.id == parts[1] } ?: return null
        if (!MessageDigest.isEqual(hash(entry.salt, secret), entry.hash)) return null
        return valid(entry.token.id)
    }

    @Synchronized
    fun configure(settings: McpSettings) = save(State(settings, state.entries))

    @Synchronized
    fun create(spec: TokenSpec, account: String): Created {
        val id = hex(bytes(6))
        // 256 random bits need no slow hash. Hexadecimal digits leave '_' as the only separator.
        val secret = "${PREFIX}_${id}_${hex(bytes(32))}"
        val salt = bytes(16)
        val token = Token(id, spec, now(), account)
        save(State(state.settings, state.entries + Entry(token, salt, hash(salt, secret))))
        return Created(token, secret)
    }

    @Synchronized
    fun update(id: String, spec: TokenSpec): Token {
        val old = state.entries.firstOrNull { it.token.id == id } ?: throw NoSuchElementException("There is no token $id")
        val token = old.token.copy(spec = spec)
        save(State(state.settings, state.entries.map { if (it === old) Entry(token, it.salt, it.hash) else it }))
        return token
    }

    @Synchronized
    fun revoke(id: String) {
        revoked += id
        save(State(state.settings, state.entries.filterNot { it.token.id == id }))
    }

    @Synchronized
    fun revokeAll() {
        revoked += state.entries.map { it.token.id }
        save(State(state.settings, emptyList()))
    }

    /** Back to the defaults, without tokens; also gives up a damaged file. */
    @Synchronized
    fun reset() {
        revoked += state.entries.map { it.token.id }
        val empty = State(McpSettings(), emptyList())
        write(render(empty))
        isDamaged = false
        state = empty
    }

    private fun isValid(token: Token): Boolean = token.id !in revoked && (token.spec.expiresAt == null || now() < token.spec.expiresAt)

    private fun save(next: State) {
        check(!isDamaged) { "The MCP file is damaged; reset it first" }
        write(render(next))
        state = next
    }

    private fun bytes(size: Int) = ByteArray(size).also(random::nextBytes)

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    private fun hash(salt: ByteArray, secret: String): ByteArray =
        MessageDigest.getInstance("SHA-256").run {
            update(salt)
            digest(secret.toByteArray())
        }

    private fun render(state: State): String = JSONObject().apply {
        put("schema", SCHEMA)
        put("enabled", state.settings.enabled)
        put("port", state.settings.port)
        put("lan", state.settings.lan)
        put("destructive", JSONArray(state.settings.destructive.sorted()))
        put("tokens", JSONArray(state.entries.map { e ->
            val spec = e.token.spec
            JSONObject().apply {
                put("id", e.token.id)
                put("createdAt", e.token.createdAt)
                put("account", e.token.account)
                put("salt", Base64.getEncoder().encodeToString(e.salt))
                put("hash", Base64.getEncoder().encodeToString(e.hash))
                put("name", spec.name)
                put("scopes", JSONArray(spec.scopes.map { it.name }))
                put("allow", JSONArray(spec.allow.sorted()))
                put("deny", JSONArray(spec.deny.sorted()))
                spec.peers?.let { peers -> put("peers", JSONArray(peers.map { JSONObject().put("type", it.type.name).put("id", it.id) })) }
                put("messageEvents", spec.messageEvents)
                put("callsPerMinute", spec.callsPerMinute)
                spec.expiresAt?.let { put("expiresAt", it) }
            }
        }))
    }.toString()

    private fun parse(text: String): State {
        val o = JSONObject(text)
        require(o.getInt("schema") == SCHEMA) { "Unknown schema" }
        val settings = McpSettings(o.getBoolean("enabled"), o.getInt("port"), o.getBoolean("lan"), strings(o.getJSONArray("destructive")))
        return State(settings, objects(o.getJSONArray("tokens")).map { t ->
            val spec = TokenSpec(
                t.getString("name"), strings(t.getJSONArray("scopes")).mapTo(LinkedHashSet(), Scope::valueOf),
                strings(t.getJSONArray("allow")), strings(t.getJSONArray("deny")),
                if (t.has("peers")) objects(t.getJSONArray("peers")).mapTo(LinkedHashSet()) { Peer(PeerType.valueOf(it.getString("type")), it.getString("id")) } else null,
                t.getBoolean("messageEvents"), t.getInt("callsPerMinute"), if (t.has("expiresAt")) t.getLong("expiresAt") else null,
            )
            Entry(
                Token(t.getString("id"), spec, t.getLong("createdAt"), t.getString("account")), Base64.getDecoder().decode(t.getString("salt")),
                Base64.getDecoder().decode(t.getString("hash")).also { require(it.size == 32) { "Not a hash" } },
            )
        })
    }

    private fun strings(a: JSONArray): Set<String> = (0 until a.length()).mapTo(LinkedHashSet(), a::getString)
    private fun objects(a: JSONArray): List<JSONObject> = (0 until a.length()).map(a::getJSONObject)

    private companion object {
        const val PREFIX = "nuke"
        const val SCHEMA = 1
    }
}
