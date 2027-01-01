package me.dartcv.nuke.mcp

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class McpPolicyTest {
    private var spec: TokenSpec? = null
    private var destructive = emptySet<String>()
    private val policy = McpPolicy({ spec }, { it in destructive })
    private fun may(audience: Audience, risk: Risk, id: String = "a.b", input: String = "{}", output: String = "{}") =
        policy.mayCall("t", id, audience, risk, input, output)

    @Test fun theWholeMatrix() {
        for (bits in 0 until 16) for (audience in Audience.entries) for (risk in Risk.entries) for (switch in listOf(false, true)) {
            val scopes = Scope.entries.filterIndexed { i, _ -> bits shr i and 1 == 1 }.toSet()
            spec = TokenSpec("a", scopes)
            destructive = if (switch) setOf("a.b") else emptySet()
            val audienceOk = audience == Audience.PUBLIC || audience == Audience.ADMIN && Scope.ADMIN in scopes
            val riskOk = when (risk) {
                Risk.READ -> Scope.READ in scopes
                Risk.WRITE -> Scope.WRITE in scopes
                Risk.DESTRUCTIVE -> Scope.DESTRUCTIVE in scopes && switch
            }
            assertEquals("$scopes $audience $risk $switch", audienceOk && riskOk, may(audience, risk))
        }
    }

    @Test fun exceptionsOfAToken() {
        spec = TokenSpec("a", setOf(Scope.READ), allow = setOf("a.b"))
        assertTrue(may(Audience.PUBLIC, Risk.WRITE))
        assertFalse(may(Audience.PUBLIC, Risk.WRITE, "a.c"))
        assertFalse("only the user's switch opens these", may(Audience.PUBLIC, Risk.DESTRUCTIVE))
        assertFalse(may(Audience.ADMIN, Risk.READ))
        assertFalse(may(Audience.UI_ONLY, Risk.READ))
        spec = TokenSpec("a", Scope.entries.toSet(), allow = setOf("a.b"), deny = setOf("a.b"))
        assertFalse(may(Audience.PUBLIC, Risk.READ))
        spec = null
        assertFalse("revoked in the meantime", may(Audience.PUBLIC, Risk.READ))
    }

    @Test fun messagesAreReadOnlyWithTheUsersConsent() {
        val output = """{"properties":{"l":{"type":"array","items":{"x-message-content":true}}}}"""
        spec = TokenSpec("a", setOf(Scope.READ), allow = setOf("a.b"))
        assertFalse("not even by name", may(Audience.PUBLIC, Risk.READ, output = output))
        spec = TokenSpec("a", setOf(Scope.READ), messageEvents = true)
        assertTrue(may(Audience.PUBLIC, Risk.READ, output = output))
    }

    private val peer = """{"type":"object","properties":{"type":{"type":"string"},"id":{"type":"string"}},"x-peer":true}"""
    private fun touch(schema: String, input: String) = policy.mayTouch("t", JSONObject(schema), JSONObject(input))
    private val mine = """{"type":"GROUP","id":"1"}"""
    private val other = """{"type":"GROUP","id":"2"}"""

    @Test fun conversationsAreFoundWhereverTheyAre() {
        spec = TokenSpec("a", peers = setOf(Peer(PeerType.GROUP, "1")))
        val shapes = listOf(
            """{"properties":{"p":$peer}}""" to { p: String -> """{"p":$p}""" },
            """{"properties":{"p":{"anyOf":[$peer,{"type":"null"}]}}}""" to { p -> """{"p":$p}""" },
            """{"properties":{"l":{"type":"array","items":$peer}}}""" to { p -> """{"l":[$mine,$p]}""" },
            """{"properties":{"m":{"type":"object","additionalProperties":$peer}}}""" to { p -> """{"m":{"k":$p}}""" },
            """{"properties":{"v":{"oneOf":[{"type":"object","properties":{"type":{"const":"x"}}},{"type":"object","properties":{"q":$peer}}]}}}""" to { p -> """{"v":{"q":$p}}""" },
        )
        for ((schema, input) in shapes) {
            assertTrue(schema, touch(schema, input(mine)))
            assertFalse(schema, touch(schema, input(other)))
        }
        assertFalse("another kind with the same id", touch(shapes[0].first, """{"p":{"type":"FRIEND","id":"1"}}"""))
    }

    @Test fun aMissingConversationIsNoWayAround() {
        val schema = """{"properties":{"p":{"anyOf":[$peer,{"type":"null"}]},"n":{"type":"integer"}}}"""
        spec = TokenSpec("a", peers = setOf(Peer(PeerType.GROUP, "1")))
        assertFalse(touch(schema, "{}"))
        assertFalse(touch(schema, """{"p":null}"""))
        val two = """{"properties":{"a":$peer,"p":{"anyOf":[$peer,{"type":"null"}]}}}"""
        assertFalse("the other one is missing", touch(two, """{"a":$mine}"""))
        assertTrue(touch(two, """{"a":$mine,"p":$mine}"""))
        val variants = """{"properties":{"a":$peer,"v":{"oneOf":[{"properties":{"type":{"const":"x"}}},{"properties":{"type":{"const":"y"},"q":$peer}}]}}}"""
        assertTrue("another variant has it", touch(variants, """{"a":$mine,"v":{"type":"x"}}"""))
        assertFalse(touch(variants, """{"a":$mine,"v":{"type":"y"}}"""))
        assertTrue("nothing to check", touch("""{"properties":{"n":{"type":"integer"}}}""", """{"n":1}"""))
        spec = TokenSpec("a")
        assertTrue("all conversations", touch(schema, """{"p":$other}"""))
        spec = null
        assertFalse(touch(schema, """{"p":$mine}"""))
    }

    @Test fun whatCannotBeCheckedChangesNothing() {
        spec = TokenSpec("a", Scope.entries.toSet(), peers = setOf(Peer(PeerType.GROUP, "1")))
        destructive = setOf("a.b")
        assertFalse("a raw packet may go anywhere", may(Audience.PUBLIC, Risk.DESTRUCTIVE))
        assertTrue(may(Audience.PUBLIC, Risk.DESTRUCTIVE, input = """{"properties":{"p":$peer}}"""))
        assertFalse("what names no conversation may change all of them", may(Audience.PUBLIC, Risk.WRITE))
        assertTrue(may(Audience.PUBLIC, Risk.WRITE, input = """{"properties":{"p":$peer}}"""))
        assertTrue("reading changes nothing", may(Audience.PUBLIC, Risk.READ))
        spec = TokenSpec("a", Scope.entries.toSet())
        assertTrue(may(Audience.PUBLIC, Risk.DESTRUCTIVE))
    }

    @Test fun aLimitedTokenListsNoConversations() {
        val list = """{"properties":{"l":{"type":"array","items":$peer}}}"""
        spec = TokenSpec("a", peers = setOf(Peer(PeerType.GROUP, "1")))
        assertFalse(may(Audience.PUBLIC, Risk.READ, output = list))
        assertTrue("it must name its own", may(Audience.PUBLIC, Risk.READ, input = """{"properties":{"p":$peer}}""", output = list))
        spec = TokenSpec("a")
        assertTrue(may(Audience.PUBLIC, Risk.READ, output = list))
    }

    @Test fun eventsAreFiltered() {
        val message = JSONObject("""{"properties":{"peer":$peer,"e":{"type":"array","items":{"x-message-content":true}}}}""")
        val plain = JSONObject("""{"properties":{"n":{"type":"integer"}}}""")
        fun see(s: TokenSpec, schema: JSONObject, p: String = mine) = policy.maySee(s, schema, JSONObject("""{"peer":$p}"""))
        assertFalse("contains messages", see(TokenSpec("a"), message))
        assertTrue(see(TokenSpec("a", messageEvents = true), message))
        assertTrue(see(TokenSpec("a"), plain))
        assertFalse(see(TokenSpec("a", setOf(Scope.WRITE), messageEvents = true), plain))
        val limited = TokenSpec("a", messageEvents = true, peers = setOf(Peer(PeerType.GROUP, "1")))
        assertTrue(see(limited, message))
        assertFalse(see(limited, message, other))
    }
}
