package me.dartcv.nuke.capability.runtime

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.Contract
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.runtime.diagnostics.LockReason

/** [declared] is what a feature or a handler named in @Requires or @Optional. */
class CallInfo(val contract: Contract<*, *>, val caller: Caller, val declared: Set<String>, val startedAt: Long)

/** Sees every call (docs/05 section 4). */
interface Interceptor {
    /** An error ends the call here. */
    fun before(call: CallInfo): CapError? = null

    fun after(call: CallInfo, result: CapResult<Any>, elapsedNanos: Long) {}
}

internal class AvailabilityInterceptor(private val reasons: (String) -> List<LockReason>) : Interceptor {
    override fun before(call: CallInfo): CapError? =
        reasons(call.contract.id).takeIf { it.isNotEmpty() }?.let { unavailable(call.contract.id, it) }
}

internal fun unavailable(id: String, reasons: List<LockReason>) = CapError(ErrorCode.UNAVAILABLE, "$id is not available", lockReasons = reasons)

/** The table of docs/05 section 5. */
internal class Permissions(private val mcpMayCall: (Caller.Mcp, Contract<*, *>) -> Boolean) : Interceptor {
    fun allows(contract: Contract<*, *>, caller: Caller, declared: Set<String>): Boolean = when (caller) {
        is Caller.Feature -> contract.audience == Audience.PUBLIC && contract.id in declared
        is Caller.Capability -> contract.id in declared
        is Caller.Mcp -> contract.audience != Audience.UI_ONLY && mcpMayCall(caller, contract)
        Caller.WebUi, Caller.System -> true
    }

    override fun before(call: CallInfo): CapError? =
        if (allows(call.contract, call.caller, call.declared)) null else forbidden(call.contract.id)
}

internal fun forbidden(id: String) = CapError(ErrorCode.FORBIDDEN, "The caller may not use $id")

internal class RateLimitInterceptor(private val callsPerMinute: (Caller) -> Int?) : Interceptor {
    private val calls = SlidingCounter(60_000_000_000)

    override fun before(call: CallInfo): CapError? {
        val limit = callsPerMinute(call.caller) ?: return null
        if (calls.tryAdd(call.caller to call.contract.id, limit, call.startedAt)) return null
        return CapError(ErrorCode.RATE_LIMITED, "More than $limit calls of ${call.contract.id} in a minute", retryable = true)
    }
}

internal class AuditInterceptor(private val log: AuditLog, private val time: () -> Long) : Interceptor {
    override fun after(call: CallInfo, result: CapResult<Any>, elapsedNanos: Long) =
        log.add(AuditEntry(time(), call.caller, call.contract.id, elapsedNanos / 1_000_000, (result as? CapResult.Err)?.error?.code))
}
