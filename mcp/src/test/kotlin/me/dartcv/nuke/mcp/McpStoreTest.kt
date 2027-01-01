package me.dartcv.nuke.mcp

import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class McpStoreTest {
    private var file: String? = null
    private var now = 1_000L
    private var broken = false

    private fun open() = McpStore({ file }, { if (broken) throw IOException("full") else file = it }, { now })
    private val store = open()

    @Test fun offUntilTheUserSaysOtherwise() {
        assertEquals(McpSettings(enabled = false, port = 8722, lan = false, destructive = emptySet()), store.settings)
        assertEquals(emptyList<Token>(), store.tokens())
        assertEquals(setOf(Scope.READ), TokenSpec("a").scopes)
        assertEquals(listOf(null, false, 60, null), TokenSpec("a").let { listOf(it.peers, it.messageEvents, it.callsPerMinute, it.expiresAt) })
    }

    @Test fun theSecretIsNotKept() {
        val made = store.create(TokenSpec("laptop"))
        assertEquals(made.token, store.authenticate(made.secret))
        assertTrue(made.secret.length > 40)
        assertFalse(file!!.contains(made.secret) || file!!.contains(made.secret.substringAfterLast('_')))
        assertFalse(made.token.toString().contains(made.secret.substringAfterLast('_')))
        assertNotEquals(made.secret, store.create(TokenSpec("laptop")).secret)
    }

    @Test fun onlyTheExactSecretWorks() {
        val made = store.create(TokenSpec("a"))
        val other = store.create(TokenSpec("b"))
        val mixed = made.secret.substringBeforeLast('_') + "_" + other.secret.substringAfterLast('_')
        for (wrong in listOf("", "x", "nuke_", made.secret + "x", made.secret.dropLast(1), mixed, made.token.id)) assertNull(wrong, store.authenticate(wrong))
    }

    @Test fun tokensEnd() {
        val made = store.create(TokenSpec("a", expiresAt = 2_000))
        assertEquals(made.token.id, store.authenticate(made.secret)?.id)
        now = 2_000
        assertNull(store.authenticate(made.secret))
        assertNull(store.valid(made.token.id))
        val b = store.create(TokenSpec("b"))
        val c = store.create(TokenSpec("c"))
        store.revoke(b.token.id)
        assertNull(store.authenticate(b.secret))
        assertEquals(c.token, store.valid(c.token.id))
        store.revokeAll()
        assertNull(store.authenticate(c.secret))
        assertEquals(emptyList<Token>(), store.tokens())
    }

    @Test fun everythingSurvivesARestart() {
        val spec = TokenSpec(
            "a", setOf(Scope.READ, Scope.ADMIN), setOf("a.b"), setOf("c.d"), setOf(Peer(PeerType.GROUP, "1")), true, 5, 9_000,
        )
        val made = store.create(spec)
        store.configure(McpSettings(true, 9000, true, setOf("x.y")))
        val again = open()
        assertEquals(made.token, again.authenticate(made.secret))
        assertEquals("5", again.tokens().single().account)
        assertEquals(spec, again.tokens().single().spec)
        assertEquals(McpSettings(true, 9000, true, setOf("x.y")), again.settings)
        val changed = again.update(made.token.id, spec.copy(name = "b", peers = emptySet()))
        assertEquals("b", changed.spec.name)
        assertEquals("the secret stays", emptySet<Peer>(), open().authenticate(made.secret)!!.spec.peers)
        assertThrows(NoSuchElementException::class.java) { again.update("nope", spec) }
    }

    @Test fun aDamagedFileLetsNobodyInAndIsKept() {
        for (text in listOf("{", "{}", "{\"schema\":2}", "{\"schema\":1,\"tokens\":[{}]}")) {
            file = text
            val damaged = open()
            assertTrue(damaged.isDamaged)
            assertFalse(damaged.settings.enabled)
            assertThrows(IllegalStateException::class.java) { damaged.create(TokenSpec("a")) }
            assertEquals(text, file)
            damaged.reset()
            assertFalse(open().isDamaged)
        }
    }

    @Test fun aFailedWriteChangesNothing() {
        val made = store.create(TokenSpec("a"))
        broken = true
        assertThrows(IOException::class.java) { store.create(TokenSpec("b")) }
        assertThrows(IOException::class.java) { store.configure(store.settings.copy(enabled = true)) }
        assertEquals(listOf(made.token), store.tokens())
        assertFalse(store.settings.enabled)
        assertThrows(IOException::class.java) { store.revoke(made.token.id) }
        assertNull("revoking holds at least until the restart", store.authenticate(made.secret))
    }

    @Test fun nonsenseIsRejected() {
        for (make in listOf<() -> Any>({ TokenSpec(" ") }, { TokenSpec("a".repeat(65)) }, { TokenSpec("a", callsPerMinute = 0) }, { McpSettings(port = 80) }, { McpSettings(port = 70_000) })) {
            assertThrows(IllegalArgumentException::class.java) { make() }
        }
    }
}

private fun McpStore.create(spec: TokenSpec) = create(spec, "5")
