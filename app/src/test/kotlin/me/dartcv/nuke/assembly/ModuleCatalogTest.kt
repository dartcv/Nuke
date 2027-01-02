package me.dartcv.nuke.assembly

import me.dartcv.nuke.generated.app.ModuleCatalog
import me.dartcv.nuke.mcp.McpPolicy
import me.dartcv.nuke.mcp.Scope
import me.dartcv.nuke.mcp.TokenSpec
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.query.resolve.Resolver
import me.dartcv.nuke.query.scan.QueryRunner
import org.junit.Assert.assertEquals
import org.junit.Test

class ModuleCatalogTest {
    /** An invalid version or range throws when the catalog loads, which on a device would stop the whole module. */
    @Test fun everyDeclarationLoads() {
        QueryRunner(ModuleCatalog.queries, Resolver(javaClass.classLoader!!))
        assertEquals(ModuleCatalog.features.size, ModuleCatalog.features.map { it.id }.toSet().size)
        assertEquals(ModuleCatalog.capabilities.size, ModuleCatalog.capabilities.map { it.id }.toSet().size)
    }

    /**
     * What an MCP client needs for each capability: the scope; whether a token for one conversation may call it too, because it names
     * every conversation that it touches; and whether the user must have allowed the token to read what friends wrote. A new
     * capability is added here on purpose, on a line of its own.
     */
    private val access = mapOf(
        "account.get" to "READ, one conversation",
        "contact.accept_request" to "WRITE, one conversation",
        "contact.check" to "WRITE, one conversation",
        "contact.delete" to "DESTRUCTIVE, one conversation",
        "contact.list_friends" to "READ",
        "contact.set_remark" to "WRITE, one conversation",
        "conversation.delete_history" to "DESTRUCTIVE, one conversation",
        "conversation.hide" to "WRITE, one conversation",
        "conversation.list" to "READ, one conversation",
        "conversation.mark_read" to "WRITE, one conversation",
        "conversation.mute" to "WRITE, one conversation",
        "conversation.pin" to "WRITE, one conversation",
        "group.list" to "READ",
        "group.members" to "READ, one conversation",
        "message.add_note" to "WRITE, one conversation",
        "message.forward" to "WRITE, one conversation",
        "message.list" to "READ, one conversation, messages",
        "message.recall" to "DESTRUCTIVE, one conversation",
        "message.send" to "WRITE, one conversation",
        "message.send_app" to "WRITE, one conversation",
        "moments.comment" to "WRITE, one conversation",
        "moments.delete" to "DESTRUCTIVE",
        "moments.like" to "WRITE, one conversation",
        "moments.list" to "READ, one conversation, messages",
        "moments.publish" to "WRITE",
        "moments.refresh" to "READ, one conversation",
        "payment.accept_transfer" to "DESTRUCTIVE, one conversation",
        "payment.open_gift" to "DESTRUCTIVE, one conversation",
        "payment.open_red_packet" to "DESTRUCTIVE, one conversation",
        "protocol.cgi_send" to "DESTRUCTIVE",
        "protocol.proto_decode" to "READ, one conversation",
        "protocol.proto_encode" to "READ, one conversation",
        "steps.like" to "WRITE, one conversation",
        "steps.rank" to "READ",
    )

    @Test fun accessOfMcpClients() {
        fun open(spec: TokenSpec) = ModuleCatalog.capabilities
            .filter { McpPolicy({ spec }, { true }).mayCall("t", it.id, it.audience, it.risk, it.inputSchema, it.outputSchema) }.map { it.id }
        val one = open(TokenSpec("a", Scope.entries.toSet(), peers = setOf(Peer(PeerType.GROUP, "1")), messageEvents = true)).toSet()
        val withoutConsent = open(TokenSpec("a", Scope.entries.toSet())).toSet()
        val found = Scope.entries.flatMap { scope ->
            open(TokenSpec("a", setOf(scope), messageEvents = true)).map { id ->
                id to scope.name + (if (id in one) ", one conversation" else "") + if (id in withoutConsent) "" else ", messages"
            }
        }
        assertEquals(access.toSortedMap().toString(), found.toMap().toSortedMap().toString())
        assertEquals("one scope opens each", found.size, found.toMap().size)
    }
}
