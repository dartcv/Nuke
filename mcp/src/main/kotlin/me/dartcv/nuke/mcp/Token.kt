package me.dartcv.nuke.mcp

import me.dartcv.nuke.capability.model.Peer

/** What a token may do (docs/09 section 4). */
enum class Scope { READ, WRITE, DESTRUCTIVE, ADMIN }

/** What the user chose for a client. */
data class TokenSpec(
    val name: String,
    val scopes: Set<Scope> = setOf(Scope.READ),
    /** Ids of capabilities allowed beyond the scopes, or refused; refusal wins. */
    val allow: Set<String> = emptySet(),
    val deny: Set<String> = emptySet(),
    /** Null means every conversation. */
    val peers: Set<Peer>? = null,
    val messageEvents: Boolean = false,
    val callsPerMinute: Int = 60,
    /** Milliseconds since the epoch; null means never. */
    val expiresAt: Long? = null,
) {
    init {
        require(name.isNotBlank() && name.length <= 64) { "A token's name has 1 to 64 characters" }
        require(callsPerMinute in 1..6000) { "callsPerMinute must be in 1..6000" }
    }
}

/** The secret is not part of it, and nobody can get it back. [account] is the uid it was made for; it does nothing for another. */
data class Token(val id: String, val spec: TokenSpec, val createdAt: Long, val account: String)

data class McpSettings(
    val enabled: Boolean = false,
    val port: Int = 8723,
    /** Listens to the local network too, not only to this device. */
    val lan: Boolean = false,
    /** Destructive capabilities that the user opened to MCP. */
    val destructive: Set<String> = emptySet(),
) {
    init {
        require(port in 1024..65535) { "port must be in 1024..65535" }
    }
}
