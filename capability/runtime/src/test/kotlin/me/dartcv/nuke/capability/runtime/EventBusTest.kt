package me.dartcv.nuke.capability.runtime

import me.dartcv.nuke.capability.codec.Codec
import org.json.JSONObject
import me.dartcv.nuke.capability.Event
import me.dartcv.nuke.capability.EventContract
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.CapabilityException
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.client.EventSubscription
import me.dartcv.nuke.capability.codec.Codecs
import me.dartcv.nuke.runtime.diagnostics.LockKind
import me.dartcv.nuke.runtime.diagnostics.LockReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EventBusTest {
    private object Ping : Event<String>
    private object Other : Event<String>

    private val threads = FakeThreads()
    private val observer = RecordingObserver()
    private val contract = EventContract(Ping, "x.pinged", Risk.READ, "S.", Codecs.STRING, "{}")
    private val rt = runtime(threads = threads, observer = observer, events = listOf(contract))
    private val client = rt.clientFor(Caller.System)
    private val sink = rt.sinkFor(Ping)
    private val got = mutableListOf<String>()

    @Test fun deliversInOrderOnTheEventThread() {
        client.subscribe(Ping) { got += "a$it" }
        client.subscribe(Ping) { got += "b$it" }
        sink.emit("1")
        sink.emit("2")
        assertTrue("nothing runs in the hook", got.isEmpty())
        assertEquals("one task is enough", 1, threads.events.size)
        threads.runEvents()
        assertEquals(listOf("a1", "b1", "a2", "b2"), got)
        sink.emit("3")
        threads.runEvents()
        assertEquals(6, got.size)
    }

    @Test fun aFailingListenerHurtsNobody() {
        client.subscribe(Ping) { error("bad") }
        client.subscribe(Ping) { got += it }
        sink.emit("1")
        sink.emit("2")
        threads.runEvents()
        assertEquals(listOf("1", "2"), got)
        assertEquals(List(2) { "listener x.pinged System bad" }, observer.log)
    }

    @Test fun cancelWorksDuringDelivery() {
        lateinit var second: EventSubscription
        client.subscribe(Ping) { second.cancel() }
        second = client.subscribe(Ping) { got += it }
        sink.emit("1")
        threads.runEvents()
        assertEquals(emptyList<String>(), got)
    }

    @Test fun aFloodDropsTheOldest() {
        client.subscribe(Ping) { got += it }
        for (i in 1..EventBus.CAPACITY + 3) sink.emit("$i")
        threads.runEvents()
        assertEquals(EventBus.CAPACITY, got.size)
        assertEquals("4", got.first())
        assertEquals(listOf("dropped x.pinged 3"), observer.log)
    }

    @Test fun jsonListenersGetWhatTheCodecWrites() {
        val codec = object : Codec<String> {
            override fun encode(value: String): Any = JSONObject().put("s", value)
            override fun decode(json: Any?, path: String): String = error("unused")
        }
        val rt = runtime(threads = threads, observer = observer, events = listOf(EventContract(Ping, "x.ping", Risk.READ, "S.", codec, "{}")))
        val texts = mutableListOf<String>()
        val subscription = rt.subscribeJson("x.ping") { texts += it.toString() }
        rt.sinkFor(Ping).emit("1")
        threads.runEvents()
        subscription.cancel()
        rt.sinkFor(Ping).emit("2")
        threads.runEvents()
        assertEquals(listOf("{\"s\":\"1\"}"), texts)
    }

    @Test fun aFloodDoesNotPushOutOtherEvents() {
        val other = EventContract(Other, "x.other", Risk.READ, "S.", Codecs.STRING, "{}")
        val both = runtime(threads = threads, observer = observer, events = listOf(contract, other))
        both.clientFor(Caller.System).subscribe(Other) { got += it }
        both.clientFor(Caller.System).subscribe(Ping) {}
        both.sinkFor(Other).emit("rare")
        for (i in 1..EventBus.CAPACITY + 3) both.sinkFor(Ping).emit("$i")
        threads.runEvents()
        assertEquals(listOf("rare"), got)
    }

    @Test fun aRefusedThreadDoesNotStopLaterEvents() {
        client.subscribe(Ping) { got += it }
        threads.eventsFail = true
        sink.emit("1")
        threads.eventsFail = false
        sink.emit("2")
        threads.runEvents()
        assertEquals(listOf("1", "2"), got)
    }

    @Test fun withoutListenersNothingIsQueued() {
        sink.emit("1")
        assertTrue(threads.events.isEmpty())
    }

    @Test fun onlyDeclaredEventsOfASourceCanBeHeard() {
        fun code(rt: CapabilityRuntime, caller: Caller, declared: Set<String> = emptySet(), event: Event<String> = Ping) =
            assertThrows(CapabilityException::class.java) { rt.clientFor(caller, declared).subscribe(event) {} }.error.code
        val feature = Caller.Feature("chat.x")
        assertEquals(ErrorCode.FORBIDDEN, code(rt, feature))
        assertEquals(ErrorCode.FORBIDDEN, code(rt, Caller.Capability("a.b")))
        assertEquals(ErrorCode.FORBIDDEN, code(rt, Caller.Mcp("t"), setOf("x.pinged")))
        rt.clientFor(feature, setOf("x.pinged")).subscribe(Ping) {}
        assertEquals(ErrorCode.UNAVAILABLE, code(rt, Caller.System, event = Other))
        assertEquals(ErrorCode.UNAVAILABLE, code(runtime(events = listOf(contract), sources = emptySet()), Caller.System))
        val locked = runtime(events = listOf(contract), availability = { listOf(LockReason(LockKind.QUERY, "q.X", null)) })
        assertEquals(ErrorCode.UNAVAILABLE, code(locked, Caller.System))
    }
}
