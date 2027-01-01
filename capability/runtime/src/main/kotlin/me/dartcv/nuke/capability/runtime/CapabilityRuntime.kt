package me.dartcv.nuke.capability.runtime

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.Contract
import me.dartcv.nuke.capability.Event
import me.dartcv.nuke.capability.EventContract
import me.dartcv.nuke.capability.HandlerThread
import me.dartcv.nuke.capability.client.Call
import me.dartcv.nuke.capability.client.CallOptions
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.CapabilityClient
import me.dartcv.nuke.capability.client.CapabilityException
import me.dartcv.nuke.capability.client.DynamicCapabilityClient
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.client.EventSubscription
import me.dartcv.nuke.capability.codec.Codec
import me.dartcv.nuke.capability.spi.EventSink
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.runtime.diagnostics.LockKind
import me.dartcv.nuke.runtime.diagnostics.LockReason
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONObject

/** The [handler] of the capability [id]; [requires] are the capabilities it may call. */
class HandlerBinding(val id: String, val handler: Handler<*, *>, val thread: HandlerThread, val requires: Set<String>)

/** Runs capabilities in one process (docs/05 sections 3-7). */
class CapabilityRuntime(
    contracts: List<Contract<*, *>>,
    events: List<EventContract<*>>,
    handlers: List<HandlerBinding>,
    /** The events that have a source in this process. */
    private val sources: Set<String>,
    private val threads: Threads,
    private val observer: RuntimeObserver,
    /** Why a capability or event cannot be used, nearest cause first; empty when it can. */
    private val availability: (String) -> List<LockReason>,
    /** Null means no limit. */
    callsPerMinute: (Caller) -> Int?,
    /** Whether the scope of an MCP token covers a capability. */
    mcpMayCall: (Caller.Mcp, Contract<*, *>) -> Boolean,
    /** Whether an MCP token may reach the conversations that a valid input names. */
    mcpMayTouch: (Caller.Mcp, Contract<*, *>, JSONObject) -> Boolean,
) {
    val audit = AuditLog()

    private val contracts: Map<String, Contract<*, *>> = contracts.sortedBy { it.id }.associateBy { it.id }
    private val byCapability: Map<Capability<*, *>, Contract<*, *>> = contracts.associateBy { it.capability }
    private val byEvent: Map<Event<*>, EventContract<*>> = events.associateBy { it.event }
    private val bus = EventBus(threads, observer)
    private val handlers: Map<String, HandlerBinding> = handlers.associateBy { it.id }
    private val locked = ConcurrentHashMap<String, LockReason>()
    private val defects = SlidingCounter(600_000_000_000)
    private val permissions = Permissions(mcpMayCall)
    private val dispatcher = Dispatcher(
        threads,
        observer,
        listOf(
            AvailabilityInterceptor(::lockReasons), permissions, RateLimitInterceptor(callsPerMinute),
            AuditInterceptor(audit, threads::currentTimeMillis),
        ),
        ::defect,
        ::clientFor,
    )

    /** The entry for callers that speak JSON. */
    val dynamic: DynamicCapabilityClient = DynamicClient(this, this.contracts, permissions, mcpMayTouch)

    /** The client of [caller], who named [declared] in @Requires or @Optional; only features and handlers need to. */
    fun clientFor(caller: Caller, declared: Set<String> = emptySet()): CapabilityClient = Client(caller, declared)

    /** Where the source of [event] puts what it sees. */
    fun <E : Any> sinkFor(event: Event<E>): EventSink<E> {
        val id = byEvent.getValue(event).id
        return EventSink { bus.emit(id, it) }
    }

    /** Hears the event [id] as JSON, for the buffer that MCP clients poll. What a client may see is not checked here. */
    fun subscribeJson(id: String, listener: (JSONObject) -> Unit): EventSubscription {
        @Suppress("UNCHECKED_CAST") // The bus carries for each event what its contract says.
        val codec = byEvent.values.first { it.id == id }.payload as Codec<Any>
        return bus.subscribe(id, Caller.System) { listener(codec.encode(it) as JSONObject) }
    }

    /** Why the event [id] cannot be heard now; empty when it can. */
    fun eventLockReasons(id: String): List<LockReason> =
        availability(id).ifEmpty { if (id in sources) emptyList() else listOf(LockReason(LockKind.EVENT, id, "No source in this process")) }

    /** Why the capability [id] cannot be used now; empty when it can. */
    fun lockReasons(id: String): List<LockReason> {
        locked[id]?.let { return listOf(it) }
        val known = availability(id)
        return if (known.isEmpty() && id !in handlers) listOf(LockReason(LockKind.CAPABILITY, id, "No handler in this process")) else known
    }

    /** Puts [id] back into service after its failure records were cleared. */
    fun unlock(id: String) {
        defects.forget(id)
        locked -= id
    }

    /** A call that could not even be made. */
    internal fun <R> failed(caller: Caller, options: CallOptions, error: CapError): Call<R> = object : Call<R> {
        override fun execute(): CapResult<R> {
            check(!threads.isMain) { BLOCKS_MAIN }
            return CapResult.Err(error)
        }

        override fun enqueue(callback: (CapResult<R>) -> Unit) = dispatcher.deliver(caller, options, callback, CapResult.Err(error))
        override fun cancel() = Unit
    }

    internal fun <Q : Any, R : Any, T : Any> call(
        contract: Contract<Q, R>, caller: Caller, declared: Set<String>, options: CallOptions, request: () -> Q, convert: (R) -> T,
    ): Call<T> = RuntimeCall(dispatcher, contract, handlers[contract.id], caller, declared, options, request, convert)

    /** Locks a handler that does not fit this WeChat at once, any other after three defects within ten minutes (docs/11 section 3). */
    private fun defect(id: String, error: Throwable): CapError {
        // A cast fails when WeChat's classes are not what the handler was written for.
        val incompatible = error is LinkageError || error is ClassCastException
        observer.handlerFailed(id, error, incompatible)
        val repeated = !incompatible && defects.add(id, threads.nanoTime()) >= 3
        if (incompatible || repeated) {
            val reason = LockReason(LockKind.FAILURE, id, if (repeated) "Three defects within ten minutes" else error.javaClass.name)
            if (locked.putIfAbsent(id, reason) == null) observer.locked(id, reason)
        }
        return if (incompatible) unavailable(id, lockReasons(id)) else CapError(ErrorCode.INTERNAL, "$id failed with ${error.javaClass.name}")
    }

    private inner class Client(private val caller: Caller, private val declared: Set<String>) : CapabilityClient {
        override fun <Q : Any, R : Any> newCall(capability: Capability<Q, R>, request: Q, options: CallOptions): Call<R> {
            @Suppress("UNCHECKED_CAST")
            val contract = byCapability[capability] as Contract<Q, R>? ?: return failed(caller, options, unavailable(capability.javaClass.name, emptyList()))
            return call(contract, caller, declared, options, { request }, { it })
        }

        override fun <E : Any> subscribe(event: Event<E>, listener: (E) -> Unit): EventSubscription {
            val id = byEvent[event]?.id ?: throw CapabilityException(unavailable(event.javaClass.name, emptyList()))
            val allowed = when (caller) {
                is Caller.Feature, is Caller.Capability -> id in declared
                // Tokens poll a buffer instead (docs/09).
                is Caller.Mcp -> false
                Caller.WebUi, Caller.System -> true
            }
            if (!allowed) throw CapabilityException(forbidden(id))
            eventLockReasons(id).takeIf { it.isNotEmpty() }?.let { throw CapabilityException(unavailable(id, it)) }
            @Suppress("UNCHECKED_CAST")
            return bus.subscribe(id, caller) { listener(it as E) }
        }
    }
}
