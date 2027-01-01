package me.dartcv.nuke.capability.runtime

import org.json.JSONObject
import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.Contract
import me.dartcv.nuke.capability.EventContract
import me.dartcv.nuke.capability.HandlerThread
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.codec.Codecs
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.runtime.diagnostics.LockReason

/** Runs nothing by itself, so that a test decides the order of everything. */
class FakeThreads : Threads {
    val workers = ArrayDeque<() -> Unit>()
    val mains = ArrayDeque<() -> Unit>()
    val timers = LinkedHashMap<() -> Unit, Long>()
    var now = 0L
    override var isMain = false

    override fun worker(work: () -> Unit) {
        workers += work
    }

    override fun main(work: () -> Unit) {
        mains += work
    }

    val events = ArrayDeque<() -> Unit>()
    var eventsFail = false

    /** Callbacks take their turn among the workers' tasks. */
    override fun callback(work: () -> Unit) {
        workers += work
    }

    override fun events(work: () -> Unit) {
        check(!eventsFail) { "no event thread" }
        events += work
    }

    fun runEvents() {
        while (true) (events.removeFirstOrNull() ?: return)()
    }

    override fun schedule(delayMs: Long, work: () -> Unit): () -> Unit {
        timers[work] = delayMs
        return { timers -= work }
    }

    override fun nanoTime(): Long = now
    override fun currentTimeMillis(): Long = 1_000

    fun runWorkers() {
        while (true) (workers.removeFirstOrNull() ?: return)()
    }

    fun expire() {
        val due = timers.keys.toList()
        timers.clear()
        due.forEach { it() }
    }
}

class RecordingObserver : RuntimeObserver {
    val log = mutableListOf<String>()

    override fun handlerFailed(id: String, error: Throwable, incompatible: Boolean) {
        synchronized(log) { log += "failed $id ${error.javaClass.simpleName} $incompatible" }
    }

    override fun locked(id: String, reason: LockReason) {
        synchronized(log) { log += "locked $id ${onLocked?.invoke(id) ?: ""}".trim() }
    }

    /** Looks at the runtime while it tells about a lock. */
    var onLocked: ((String) -> Any)? = null

    override fun repliedTwice(id: String) {
        log += "twice $id"
    }

    override fun repliedLate(id: String) {
        log += "late $id"
    }

    override fun callbackFailed(caller: Caller, error: Throwable) {
        log += "callback $caller ${error.message}"
    }

    override fun listenerFailed(id: String, caller: Caller, error: Throwable) {
        synchronized(log) { log += "listener $id $caller ${error.message}" }
    }

    override fun eventsRefused(error: Throwable) {
        log += "refused ${error.message}"
    }

    override fun eventsDropped(id: String, count: Int) {
        synchronized(log) { log += "dropped $id $count" }
    }
}

/** A capability from text to text whose handler the test writes. */
class Echo(
    val id: String,
    val risk: Risk = Risk.READ,
    audience: Audience = Audience.PUBLIC,
    val thread: HandlerThread = HandlerThread.WORKER,
    val requires: Set<String> = emptySet(),
    val handle: (HandlerContext, String, Reply<String>) -> Unit = { _, q, reply -> reply.ok(q) },
) : Capability<String, String> {
    val contract = Contract(this, id, risk, audience, "S.", 10_000, Codecs.STRING, Codecs.STRING, "{}", "{}")
    val binding = HandlerBinding(id, object : Handler<String, String> {
        override fun handle(ctx: HandlerContext, request: String, reply: Reply<String>) = handle.invoke(ctx, request, reply)
    }, thread, requires)
}

fun runtime(
    vararg echoes: Echo,
    threads: Threads = FakeThreads(),
    observer: RuntimeObserver = RecordingObserver(),
    callsPerMinute: (Caller) -> Int? = { null },
    events: List<EventContract<*>> = emptyList(),
    sources: Set<String> = events.mapTo(HashSet()) { it.id },
    mcpMayCall: (Caller.Mcp, Contract<*, *>) -> Boolean = { _, _ -> false },
    mcpMayTouch: (Caller.Mcp, Contract<*, *>, JSONObject) -> Boolean = { _, _, _ -> false },
    availability: (String) -> List<LockReason> = { emptyList() },
) = CapabilityRuntime(
    echoes.map { it.contract }, events, echoes.map { it.binding }, sources, threads, observer, availability, callsPerMinute, mcpMayCall, mcpMayTouch,
)
