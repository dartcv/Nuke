package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.Contract
import me.dartcv.nuke.capability.EventContract
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.CapabilityClient
import me.dartcv.nuke.capability.client.DynamicCapabilityClient
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.client.EventSubscription
import me.dartcv.nuke.capability.impl.EventSourceDescriptor
import me.dartcv.nuke.capability.impl.HandlerDescriptor
import me.dartcv.nuke.capability.impl.HandlerServices
import me.dartcv.nuke.capability.impl.Needs
import me.dartcv.nuke.capability.runtime.AuditEntry
import me.dartcv.nuke.capability.runtime.CapabilityRuntime
import me.dartcv.nuke.capability.runtime.HandlerBinding
import me.dartcv.nuke.capability.runtime.RuntimeObserver
import me.dartcv.nuke.capability.runtime.Threads
import me.dartcv.nuke.capability.spi.Bootstrappable
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.feature.api.runtime.ContractAccess
import me.dartcv.nuke.feature.api.runtime.ContractState
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.mcp.McpPolicy
import me.dartcv.nuke.query.QueryStatus
import me.dartcv.nuke.query.QueryStore
import me.dartcv.nuke.runtime.annotation.Stage
import me.dartcv.nuke.runtime.diagnostics.FailurePhase
import me.dartcv.nuke.runtime.diagnostics.FailureRecord
import me.dartcv.nuke.runtime.diagnostics.LockKind
import me.dartcv.nuke.runtime.diagnostics.LockReason
import me.dartcv.nuke.runtime.diagnostics.OwnerType
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.log.Log
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONObject

/**
 * Connects the capability runtime with queries, Hooks and failure records. A process that runs no capabilities gets no
 * [handlers] and no [sources], and every contract is locked there.
 */
internal class CapabilityHost(
    val contracts: List<Contract<*, *>>,
    val events: List<EventContract<*>>,
    handlers: List<HandlerDescriptor>,
    sources: List<EventSourceDescriptor>,
    private val safeMode: Boolean,
    private val queries: QueryStore,
    private val host: HostServices,
    private val hooks: (owner: String) -> HookService,
    threads: Threads,
    mcp: McpPolicy,
    private val onFailure: (OwnerType, String, FailurePhase, Throwable) -> Unit,
    /** Something was locked; any thread. */
    private val onChange: () -> Unit,
) : ContractAccess {
    /** One handler or event source. */
    private class Part(val id: String, val stage: Stage, val needs: Needs, val create: (HandlerServices) -> Any) {
        class Running(val instance: Any, val hooks: OwnedHooks)

        /** Guarded by the part itself. */
        var running: Running? = null
    }

    private val parts: Map<String, Part> =
        (handlers.map { Part(it.id, it.stage, it.needs, it::create) } + sources.map { Part(it.id, it.stage, it.needs, it::create) }).associateBy { it.id }
    private val eventIds = events.mapTo(HashSet()) { it.id }
    private val ids: Map<Any, String> = contracts.associate { it.capability as Any to it.id } + events.associate { it.event as Any to it.id }
    private val types: Map<String, OwnerType> = ids.values.associateWith { if (it in eventIds) OwnerType.EVENT else OwnerType.CAPABILITY }
    private val locked = ConcurrentHashMap<String, LockReason>()
    private val reached: MutableSet<Stage> = ConcurrentHashMap.newKeySet()

    private val runtime = CapabilityRuntime(
        contracts, events,
        handlers.map { HandlerBinding(it.id, StartedHandler(parts.getValue(it.id)), it.thread, (it.needs.contracts + it.needs.optionalContracts).toSet()) },
        sources.mapTo(HashSet()) { it.id }, threads, Observer(),
        availability = { problem(it)?.reasons.orEmpty() },
        // The MCP server counts requests itself; the module's own callers have no limit.
        callsPerMinute = { null },
        mcpMayCall = { caller, contract ->
            mcp.mayCall(caller.tokenId, contract.id, contract.audience, contract.risk, contract.inputSchema, contract.outputSchema)
        },
        mcpMayTouch = { caller, contract, input -> mcp.mayTouch(caller.tokenId, JSONObject(contract.inputSchema), input) },
    )

    /** For callers that speak JSON. */
    val dynamic: DynamicCapabilityClient get() = runtime.dynamic

    /** The latest calls, oldest first. */
    fun calls(): List<AuditEntry> = runtime.audit.entries()

    fun subscribeJson(eventId: String, listener: (JSONObject) -> Unit): EventSubscription = runtime.subscribeJson(eventId, listener)

    /** Main thread. Starts what belongs to [stage]. */
    fun bootstrap(stage: Stage) {
        reached += stage
        startReached()
    }

    /** Main thread. Starts what waited for query results; the features are told separately. */
    fun queriesChanged() = startReached()

    /** Keeps [ids] out of service until [unlock]; at startup these have failure records. */
    fun lock(ids: Set<String>) {
        for (id in ids) if (id in types) locked[id] = LockReason(LockKind.FAILURE, id, "Failed at an earlier start")
    }

    /** Main thread. Puts [id], or everything, back into service. */
    fun unlock(id: String?) {
        for (one in if (id == null) types.keys else setOf(id)) {
            locked -= one
            runtime.unlock(one)
        }
        startReached()
    }

    /** Any thread. A Hook of [owner] failed; the caller has recorded that. */
    fun callbackFailed(owner: String) {
        if (owner in types) lock(owner, "A Hook callback failed")
    }

    /** Null when [id] is neither a capability nor an event. */
    fun ownerType(id: String): OwnerType? = types[id]

    override fun idOf(contract: Any): String? = ids[contract]

    override fun clientFor(featureId: String, declared: Set<String>): CapabilityClient = runtime.clientFor(Caller.Feature(featureId), declared)

    override fun state(id: String): ContractState {
        val reasons = if (id in eventIds) runtime.eventLockReasons(id) else runtime.lockReasons(id)
        if (reasons.isEmpty()) return ContractState.AVAILABLE
        return ContractState(reasons, reasons.none { it.kind == LockKind.FAILURE } && problem(id)?.isPending == true)
    }

    /** Why [id] cannot work, as far as this class knows: the first thing that is broken, else the first that needs a scan. */
    private fun problem(id: String): ContractState? {
        if (safeMode) return ContractState(listOf(LockReason(LockKind.CAPABILITY, id, "Safe mode is on")), false)
        locked[id]?.let { return ContractState(listOf(it), false) }
        val needs = parts[id]?.needs ?: return null
        val results = queries.snapshot()
        val missing = needs.queries.filter { results.entry(it).status != QueryStatus.OK }
            .map { ContractState(results.reasons(it), results.entry(it).status == QueryStatus.PENDING) } +
            needs.contracts.map(::state).filterNot { it.isAvailable }
        val first = missing.firstOrNull { !it.isPending } ?: missing.firstOrNull() ?: return null
        val own = LockReason(if (id in eventIds) LockKind.EVENT else LockKind.CAPABILITY, id, null)
        return ContractState(listOf(own) + first.reasons, first.isPending)
    }

    private fun startReached() {
        for (part in parts.values) if (part.stage in reached) start(part)
    }

    /** The running instance; null when it is locked or could not start, which locks it. */
    private fun start(part: Part): Any? {
        val error = synchronized(part) {
            // Work may have waited while its capability was locked. A lock is set before stop() comes here.
            if (!state(part.id).isAvailable) return null
            part.running?.let { return it.instance }
            val owned = OwnedHooks(hooks(part.id))
            try {
                val results = queries.snapshot().resultsFor(part.id, part.needs.queries + part.needs.optionalQueries)
                val instance = part.create(HandlerServices(owned, results, host) { runtime.sinkFor(it) })
                (instance as? Bootstrappable)?.bootstrap()
                part.running = Part.Running(instance, owned)
                return instance
            } catch (t: Throwable) {
                if (t is VirtualMachineError) throw t
                owned.close()
                t
            }
        }
        onFailure(types.getValue(part.id), part.id, FailurePhase.BOOTSTRAP, error)
        lock(part.id, error.javaClass.name)
        return null
    }

    private fun lock(id: String, detail: String) {
        locked[id] = LockReason(LockKind.FAILURE, id, detail)
        stop(id)
        onChange()
    }

    private fun stop(id: String) {
        val part = parts[id] ?: return
        synchronized(part) { part.running.also { part.running = null } }?.hooks?.close()
    }

    /** Starts its handler with the first call, if that comes before the handler's stage. */
    private inner class StartedHandler(private val part: Part) : Handler<Any, Any> {
        override fun handle(ctx: HandlerContext, request: Any, reply: Reply<Any>) {
            @Suppress("UNCHECKED_CAST") // The processor checks that the types are those of the contract.
            val handler = start(part) as Handler<Any, Any>? ?: return reply.err(ErrorCode.UNAVAILABLE, "${part.id} is not in service")
            handler.handle(ctx, request, reply)
        }
    }

    private inner class Observer : RuntimeObserver {
        override fun handlerFailed(id: String, error: Throwable, incompatible: Boolean) =
            onFailure(OwnerType.CAPABILITY, id, if (incompatible) FailurePhase.HANDLER_LINKAGE else FailurePhase.HANDLER_INTERNAL, error)

        override fun locked(id: String, reason: LockReason) {
            stop(id)
            onChange()
        }

        override fun repliedTwice(id: String) = Log.w("capability_replied_twice id=$id")
        override fun repliedLate(id: String) = Log.i("capability_replied_late id=$id")
        override fun callbackFailed(caller: Caller, error: Throwable) = failed(caller, "system.capabilities", error)
        override fun listenerFailed(id: String, caller: Caller, error: Throwable) = failed(caller, id, error)
        override fun eventsRefused(error: Throwable) = onFailure(OwnerType.SYSTEM, "system.events", FailurePhase.EVENT_DELIVERY, error)
        override fun eventsDropped(id: String, count: Int) = Log.w("events_dropped id=$id count=$count")

        /** The mistake is the caller's, not that of the capability it used. */
        private fun failed(caller: Caller, other: String, error: Throwable) {
            val (type, id) = when (caller) {
                is Caller.Feature -> OwnerType.FEATURE to caller.featureId
                is Caller.Capability -> OwnerType.CAPABILITY to caller.capabilityId
                else -> (types[other] ?: OwnerType.SYSTEM) to other
            }
            onFailure(type, id, FailurePhase.EVENT_DELIVERY, error)
        }
    }

    companion object {
        /** What stays locked at startup. A record of another WeChat says nothing about this one. */
        fun lockedByRecords(records: List<FailureRecord>, hostIdentity: String): Set<String> = records
            .filter { (it.ownerType == OwnerType.CAPABILITY || it.ownerType == OwnerType.EVENT) && locksNextStart(it.phase) && it.hostIdentity == hostIdentity }
            .mapTo(HashSet()) { it.ownerId }

        /** Defects of a handler lock it in their process only (docs/11 section 3). */
        fun locksNextStart(phase: FailurePhase): Boolean = when (phase) {
            FailurePhase.BOOTSTRAP, FailurePhase.BEFORE_CALLBACK, FailurePhase.AFTER_CALLBACK, FailurePhase.REPLACE_CALLBACK,
            FailurePhase.INTERCEPT_CALLBACK,
            -> true
            else -> false
        }
    }
}
