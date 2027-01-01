package me.dartcv.nuke.capability.client

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.Event
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.runtime.diagnostics.LockReason
import org.json.JSONObject

/** Calls capabilities for one caller, whose identity is part of the client (docs/05 section 3). */
interface CapabilityClient {
    fun <Q : Any, R : Any> newCall(capability: Capability<Q, R>, request: Q, options: CallOptions = CallOptions.DEFAULT): Call<R>

    /** [listener] runs on the event thread. Throws [CapabilityException] when the caller may not listen to [event]. */
    fun <E : Any> subscribe(event: Event<E>, listener: (E) -> Unit): EventSubscription
}

/** One use of a capability; it runs at most once. */
interface Call<R> {
    /** Waits for the result; not allowed on the main thread. */
    fun execute(): CapResult<R>

    /** [callback] gets the result exactly once. */
    fun enqueue(callback: (CapResult<R>) -> Unit)

    /** Ends the call with CANCELLED unless it has a result already; the handler may notice and stop. */
    fun cancel()
}

fun interface EventSubscription {
    fun cancel()
}

data class CallOptions(
    /** Can only shorten the contract's own timeout. */
    val timeoutMs: Long? = null,
    val callbackOnMain: Boolean = false,
) {
    init {
        require(timeoutMs == null || timeoutMs > 0) { "timeoutMs must be positive" }
    }

    companion object {
        val DEFAULT = CallOptions()
    }
}

class CapabilityException(val error: CapError) : RuntimeException("${error.code}: ${error.message}")

/** Who calls (docs/05 section 5). */
sealed interface Caller {
    data class Feature(val featureId: String) : Caller
    data class Mcp(val tokenId: String) : Caller
    data object WebUi : Caller
    data class Capability(val capabilityId: String) : Caller
    data object System : Caller
}

/** The entry for callers that speak JSON: MCP, the settings page and other processes (docs/05 section 10). */
interface DynamicCapabilityClient {
    /** What [caller] may call, whether or not it is available. */
    fun describe(caller: Caller): List<CapabilityInfo>

    fun callJson(id: String, input: JSONObject, caller: Caller, options: CallOptions = CallOptions.DEFAULT): Call<JSONObject>
}

data class CapabilityInfo(
    val id: String,
    val risk: Risk,
    val audience: Audience,
    val summary: String,
    val inputSchema: String,
    val outputSchema: String,
    val available: Boolean,
    val lockReasons: List<LockReason>,
)
