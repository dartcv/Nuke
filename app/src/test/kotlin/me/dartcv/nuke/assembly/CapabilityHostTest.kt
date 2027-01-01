package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.Contract
import me.dartcv.nuke.capability.Event
import me.dartcv.nuke.capability.EventContract
import me.dartcv.nuke.capability.HandlerThread
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.client.CallOptions
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.codec.Codecs
import me.dartcv.nuke.capability.impl.EventSourceDescriptor
import me.dartcv.nuke.capability.impl.HandlerDescriptor
import me.dartcv.nuke.capability.impl.HandlerServices
import me.dartcv.nuke.capability.impl.Needs
import me.dartcv.nuke.capability.runtime.Threads
import me.dartcv.nuke.capability.spi.Bootstrappable
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.mcp.McpPolicy
import me.dartcv.nuke.query.ClassQuery
import me.dartcv.nuke.query.QueryEntry
import me.dartcv.nuke.query.QueryNode
import me.dartcv.nuke.query.QueryStatus
import me.dartcv.nuke.query.QueryStore
import me.dartcv.nuke.runtime.annotation.Stage
import me.dartcv.nuke.runtime.diagnostics.FailurePhase
import me.dartcv.nuke.runtime.diagnostics.FailureRecord
import me.dartcv.nuke.runtime.diagnostics.OwnerType
import me.dartcv.nuke.runtime.loader.LoaderKind
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.hook.Subscription
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CapabilityHostTest {
    private object One : Capability<String, String>
    private object Two : Capability<String, String>
    private object Seen : Event<String>
    private object Q : ClassQuery(1, {})

    /** Everything runs at once, on the thread of the test. */
    private object Direct : Threads {
        /** Takes the work instead of running it. */
        var queue: MutableList<() -> Unit>? = null
        override val isMain = false
        override fun worker(work: () -> Unit) {
            queue?.add(work) ?: work()
        }
        override fun callback(work: () -> Unit) = work()
        override fun main(work: () -> Unit) = work()
        override fun events(work: () -> Unit) = work()
        override fun schedule(delayMs: Long, work: () -> Unit): () -> Unit = {}
        override fun nanoTime() = 0L
        override fun currentTimeMillis() = 0L
    }

    private class Source(val body: () -> Unit) : Bootstrappable {
        override fun bootstrap() = body()
    }

    private val log = mutableListOf<String>()
    private val store = QueryStore(listOf(QueryNode("q.X", Q, emptyList())), javaClass.classLoader!!)
    private val target = String::class.java.getMethod("length")
    private var handle: (Reply<String>) -> Unit = { it.ok("fine") }
    private var bootstrap: (HandlerServices) -> Unit = { it.hooks.before(target) {} }

    private val hooks = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(HookService::class.java)) { _, m, _ ->
        log += "hook ${m.name}"
        object : Subscription {
            override val owner = "x"
            override fun unsubscribe() {
                log += "unhook"
            }
        }
    } as HookService

    private fun needs(queries: List<String> = emptyList(), contracts: List<String> = emptyList()) = Needs(queries, emptyList(), contracts, emptyList())

    private fun handler(id: String, needs: Needs) = HandlerDescriptor(id, HandlerThread.WORKER, Stage.EARLY, needs) {
        object : Handler<String, String> {
            override fun handle(ctx: HandlerContext, request: String, reply: Reply<String>) = handle(reply)
        }
    }

    private fun contract(c: Capability<String, String>, id: String) =
        Contract(c, id, Risk.READ, Audience.PUBLIC, "S.", 1000, Codecs.STRING, Codecs.STRING, "{}", "{}")

    private fun host(
        safeMode: Boolean = false,
        handlers: List<HandlerDescriptor> = listOf(handler("a.one", needs(listOf("q.X"))), handler("a.two", needs(contracts = listOf("a.one")))),
    ) = CapabilityHost(
        listOf(contract(One, "a.one"), contract(Two, "a.two")), listOf(EventContract(Seen, "a.seen", Risk.READ, "S.", Codecs.STRING, "{}")),
        handlers, listOf(EventSourceDescriptor("a.seen", Stage.EARLY, needs()) { s -> Source { bootstrap(s) } }),
        safeMode, store, Proxy.newProxyInstance(javaClass.classLoader, arrayOf(HostServices::class.java)) { _, _, _ -> null } as HostServices,
        { hooks }, Direct, McpPolicy({ null }, { false }),
        { type, id, phase, error -> log += "$type $id $phase ${error.javaClass.simpleName}" }, { log += "changed" },
    )

    private fun publish(status: QueryStatus) =
        store.publish(mapOf("q.X" to QueryEntry(1, status, if (status == QueryStatus.OK) listOf("Ljava/lang/String;") else emptyList())))

    private fun CapabilityHost.chain(id: String) = state(id).reasons.map { it.subjectId }
    private fun CapabilityHost.call(c: Capability<String, String>) = clientFor("f.x", setOf("a.one", "a.two")).newCall(c, "", CallOptions.DEFAULT).execute()

    @Test fun reasonsLeadToTheQuery() {
        val host = host()
        assertEquals(listOf("a.two", "a.one", "q.X"), host.chain("a.two"))
        assertTrue("only a scan is missing", host.state("a.two").isPending)
        publish(QueryStatus.NOT_FOUND)
        assertEquals(listOf("a.two", "a.one", "q.X"), host.chain("a.two"))
        assertFalse(host.state("a.two").isPending)
        publish(QueryStatus.OK)
        assertTrue(host.state("a.two").isAvailable)
        assertEquals("fine", (host.call(Two) as CapResult.Ok).value)
    }

    @Test fun contractsAreFoundByTheirObjects() {
        val host = host()
        assertEquals(listOf("a.one", "a.seen", null), listOf(One, Seen, Any()).map(host::idOf))
    }

    @Test fun withoutAHandlerItIsLocked() {
        val state = host(handlers = emptyList()).state("a.one")
        assertFalse(state.isAvailable || state.isPending)
    }

    @Test fun safeModeStartsNothing() {
        publish(QueryStatus.OK)
        val host = host(safeMode = true)
        host.bootstrap(Stage.EARLY)
        assertEquals(emptyList<String>(), log)
        assertFalse(host.state("a.one").isAvailable || host.state("a.seen").isAvailable)
    }

    @Test fun sourcesStartOnceAtTheirStage() {
        val host = host()
        host.bootstrap(Stage.CRITICAL)
        assertEquals(emptyList<String>(), log)
        host.bootstrap(Stage.EARLY)
        host.queriesChanged()
        assertEquals(listOf("hook before"), log)
    }

    @Test fun aFailedStartLocksOnlyItsOwner() {
        publish(QueryStatus.OK)
        bootstrap = {
            it.hooks.before(target) {}
            throw NoSuchMethodException("m")
        }
        val host = host()
        host.bootstrap(Stage.EARLY)
        assertEquals(listOf("hook before", "unhook", "EVENT a.seen BOOTSTRAP NoSuchMethodException", "changed"), log)
        assertFalse(host.state("a.seen").isAvailable)
        assertTrue(host.state("a.one").isAvailable)
        log.clear()
        bootstrap = { it.hooks.before(target) {} }
        host.queriesChanged()
        assertEquals("still locked", emptyList<String>(), log)
        host.unlock("a.seen")
        assertEquals(listOf("hook before"), log)
        assertTrue(host.state("a.seen").isAvailable)
    }

    @Test fun aFailedHookLocksItsOwner() {
        val host = host()
        host.bootstrap(Stage.EARLY)
        log.clear()
        host.callbackFailed("f.other")
        assertEquals(emptyList<String>(), log)
        host.callbackFailed("a.seen")
        assertEquals(listOf("unhook", "changed"), log)
        assertFalse(host.state("a.seen").isAvailable)
        assertEquals(listOf(OwnerType.EVENT, OwnerType.CAPABILITY, null), listOf("a.seen", "a.one", "f.x").map(host::ownerType))
    }

    @Test fun aHandlerThatDoesNotFitIsLockedUntilCleared() {
        publish(QueryStatus.OK)
        val host = host()
        handle = { throw NoSuchFieldError("f") }
        host.call(One)
        assertEquals(listOf("CAPABILITY a.one HANDLER_LINKAGE NoSuchFieldError", "changed"), log)
        assertEquals(listOf("a.two", "a.one"), host.chain("a.two"))
        handle = { it.ok("fine") }
        host.unlock(null)
        assertTrue(host.call(Two) is CapResult.Ok)
    }

    @Test fun recordsLockAtTheNextStart() {
        publish(QueryStatus.OK)
        val host = host()
        host.lock(setOf("a.seen"))
        host.bootstrap(Stage.EARLY)
        assertEquals(emptyList<String>(), log)
        assertFalse(host.state("a.seen").isAvailable)
        fun record(id: String, type: OwnerType, phase: FailurePhase, identity: String) =
            FailureRecord(type, id, phase, "E", null, "", 0, "9", identity, LoaderKind.XPOSED82, "b", "host")
        val records = listOf(
            record("a", OwnerType.CAPABILITY, FailurePhase.BOOTSTRAP, "now"), record("b", OwnerType.EVENT, FailurePhase.BEFORE_CALLBACK, "now"),
            record("c", OwnerType.FEATURE, FailurePhase.BOOTSTRAP, "now"), record("d", OwnerType.CAPABILITY, FailurePhase.HANDLER_LINKAGE, "now"),
            record("e", OwnerType.EVENT, FailurePhase.BOOTSTRAP, "before an update of WeChat"),
        )
        assertEquals(setOf("a", "b"), CapabilityHost.lockedByRecords(records, "now"))
        assertEquals(
            listOf(FailurePhase.BOOTSTRAP, FailurePhase.BEFORE_CALLBACK, FailurePhase.AFTER_CALLBACK, FailurePhase.REPLACE_CALLBACK, FailurePhase.INTERCEPT_CALLBACK),
            FailurePhase.entries.filter { CapabilityHost.locksNextStart(it) }.sortedBy { if (it == FailurePhase.BOOTSTRAP) -1 else it.ordinal },
        )
    }

    @Test fun aCallThatWaitedDoesNotRunOnceLocked() {
        publish(QueryStatus.OK)
        val host = host()
        val queue = mutableListOf<() -> Unit>()
        Direct.queue = queue
        try {
            val results = mutableListOf<CapResult<String>>()
            handle = { log += "ran" }
            host.clientFor("f.x", setOf("a.one")).newCall(One, "", CallOptions.DEFAULT).enqueue { results += it }
            host.callbackFailed("a.one")
            log.clear()
            queue.single()()
            assertEquals(emptyList<String>(), log)
            assertEquals(ErrorCode.UNAVAILABLE, (results.single() as CapResult.Err).error.code)
        } finally {
            Direct.queue = null
        }
    }

    @Test fun aHandlerCanBeCalledBeforeItsStage() {
        publish(QueryStatus.OK)
        assertTrue(host().call(One) is CapResult.Ok)
    }

    @Test fun brokenListenersAreRecordedForTheirFeature() {
        lateinit var services: HandlerServices
        bootstrap = { services = it }
        val host = host()
        host.bootstrap(Stage.EARLY)
        host.clientFor("f.x", setOf("a.seen")).subscribe(Seen) { error("broken") }
        services.sink(Seen).emit("1")
        assertEquals(listOf("FEATURE f.x EVENT_DELIVERY IllegalStateException"), log)
    }
}
