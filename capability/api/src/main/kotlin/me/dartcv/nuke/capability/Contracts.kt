package me.dartcv.nuke.capability

import me.dartcv.nuke.capability.codec.Codec

/** An operation on WeChat, or on the module itself, declared by an object with @CapabilitySpec (docs/05 section 2). */
interface Capability<Q : Any, R : Any>

/** A notification from WeChat, declared by an object with @EventSpec. */
interface Event<E : Any>

enum class Risk { READ, WRITE, DESTRUCTIVE }

/** Who may call a capability at all (docs/05 section 5). */
enum class Audience {
    PUBLIC,

    /** Management of the module; an MCP token needs the admin scope. */
    ADMIN,

    /** Handles secrets; only the settings page, never an MCP token. */
    UI_ONLY,
}

/** What the KSP processor generates for a [capability]. */
class Contract<Q : Any, R : Any>(
    val capability: Capability<Q, R>,
    val id: String,
    val risk: Risk,
    val audience: Audience,
    val summary: String,
    val timeoutMs: Long,
    val request: Codec<Q>,
    val response: Codec<R>,
    val inputSchema: String,
    val outputSchema: String,
)

/** What the KSP processor generates for an [event]. */
class EventContract<E : Any>(
    val event: Event<E>,
    val id: String,
    val risk: Risk,
    val summary: String,
    val payload: Codec<E>,
    val schema: String,
)
