package me.dartcv.nuke.runtime.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread

class HookDispatcherTest {
    @Suppress("unused")
    class Target {
        fun greet(name: String): String = "hi $name"
        fun count(): Int = 0
        fun touch() {}
    }

    private val greet = Target::class.java.getDeclaredMethod("greet", String::class.java)
    private val count = Target::class.java.getDeclaredMethod("count")
    private val ctor = Target::class.java.getDeclaredConstructor()
    private val target = Target()
    private val log = mutableListOf<String>()
    private val failures = mutableListOf<HookFailure>()
    private val backend = FakeBackend(chain = false)
    private val dispatcher = HookDispatcher(backend) { failures += it }
    private val svc = dispatcher.serviceFor("feature.a")

    @Test fun beforeRunsHighToLowAndAfterLowToHigh() {
        listOf(10, 50, 90).forEach { p ->
            svc.before(greet, p) { log += "b$p" }
            svc.after(greet, p) { log += "a$p" }
        }
        backend.call(greet, target, "x")
        assertEquals(listOf("b90", "b50", "b10", "a10", "a50", "a90"), log)
    }

    @Test fun returnEarlySkipsOriginalAndLowerPriorities() {
        svc.before(greet, 90) { returnEarly("early") }
        svc.before(greet, 10) { log += "b10" }
        svc.after(greet, 10) { log += "a10" }
        assertEquals(Outcome.Returned("early"), backend.call(greet, target, "x") { log += "orig"; Outcome.Returned("o") })
        assertEquals(emptyList<String>(), log)
    }

    @Test fun afterCanRewriteOutcome() {
        svc.after(greet) { outcome = Outcome.Returned("y") }
        assertEquals(Outcome.Returned("y"), backend.call(greet, target, "x") { Outcome.Returned("o") })
    }

    @Test fun callbackErrorIsIsolatedAndReported() {
        svc.before(greet, 90) { throw IllegalStateException("boom") }
        svc.before(greet, 10) { log += "b10" }
        assertEquals(Outcome.Returned("o"), backend.call(greet, target, "x") { Outcome.Returned("o") })
        assertEquals(listOf("b10"), log)
        assertEquals(HookPhase.BEFORE, failures.single().phase)
        assertEquals("feature.a", failures.single().owner)
    }

    @Test fun callbackErrorRollsBackItsChanges() {
        svc.before(greet) { args[0] = "changed"; error("boom") }
        backend.call(greet, target, "orig") { args -> log += args[0] as String; Outcome.Returned(null) }
        assertEquals(listOf("orig"), log)
    }

    @Test fun failingSinkDoesNotReachHost() {
        val d = HookDispatcher(backend) { error("sink") }
        d.serviceFor("feature.a").before(greet) { error("boom") }
        assertEquals(Outcome.Returned("o"), backend.call(greet, target, "x") { Outcome.Returned("o") })
    }

    @Test fun oneBackendAttachPerTarget() {
        dispatcher.serviceFor("a").before(greet) {}
        dispatcher.serviceFor("b").after(greet) {}
        assertEquals(1, backend.attachCount)
    }

    @Test fun attachFailureRollsBack() {
        backend.failNextAttach = true
        assertThrows(IllegalStateException::class.java) { svc.before(greet) { log += "leaked" } }
        svc.before(greet) { log += "ok" }
        backend.call(greet, target, "x")
        assertEquals(listOf("ok"), log)
        assertEquals(1, backend.attachCount)
    }

    @Test fun unsubscribeIsIdempotentAndStopsFutureCalls() {
        val s = svc.before(greet) { log += "b" }
        s.unsubscribe()
        s.unsubscribe()
        backend.call(greet, target, "x")
        assertEquals(emptyList<String>(), log)
    }

    @Test fun inFlightCallCompletesAfterUnsubscribe() {
        lateinit var other: Subscription
        svc.before(greet, 90) { other.unsubscribe() }
        other = svc.after(greet, 10) { log += "a10" }
        backend.call(greet, target, "x")
        backend.call(greet, target, "x")
        assertEquals(listOf("a10"), log)
    }

    @Test fun frameIsInvalidAfterCallback() {
        var saved: BeforeFrame? = null
        svc.before(greet) { saved = this }
        backend.call(greet, target, "x")
        assertThrows(IllegalStateException::class.java) { saved!!.args[0] }
    }

    @Test fun frameIsInvalidOnAnotherThread() {
        var seen: Throwable? = null
        svc.before(greet) { thread { seen = runCatching { receiver }.exceptionOrNull() }.join() }
        backend.call(greet, target, "x")
        assertTrue(seen is IllegalStateException)
    }

    @Test fun replaceRunsInsteadOfOriginal() {
        svc.before(greet) { log += "b" }
        svc.replace(greet) { log += "r"; Outcome.Returned("r") }
        svc.after(greet) { log += "a" }
        assertEquals(Outcome.Returned("r"), backend.call(greet, target, "x") { log += "orig"; Outcome.Returned("o") })
        assertEquals(listOf("b", "r", "a"), log)
    }

    @Test fun secondReplaceOnSameTargetFails() {
        dispatcher.serviceFor("feature.first").replace(greet) { Outcome.Returned("1") }
        val e = assertThrows(IllegalStateException::class.java) {
            dispatcher.serviceFor("feature.second").replace(greet) { Outcome.Returned("2") }
        }
        assertTrue(e.message!!.contains("feature.first"))
    }

    @Test fun replaceErrorFallsBackToOriginal() {
        svc.replace(greet) { error("boom") }
        assertEquals(Outcome.Returned("o"), backend.call(greet, target, "x") { Outcome.Returned("o") })
        assertEquals(HookPhase.REPLACE, failures.single().phase)
    }

    @Test fun wrongTypeEarlyReturnIsACallbackError() {
        svc.before(count) { returnEarly(null) }
        assertEquals(Outcome.Returned(7), backend.call(count, target) { Outcome.Returned(7) })
        assertTrue(failures.single().error is IllegalArgumentException)
    }

    @Test fun reentrantCallGetsItsOwnFrame() {
        svc.before(greet) {
            if (args[0] == "outer") {
                log += (backend.call(greet, target, "inner") { a -> Outcome.Returned(a[0]) } as Outcome.Returned).value as String
            }
            log += args[0] as String
        }
        backend.call(greet, target, "outer") { a -> Outcome.Returned(a[0]) }
        assertEquals(listOf("inner", "inner", "outer"), log)
        assertEquals(emptyList<HookFailure>(), failures)
    }

    @Test fun constructorAllowsOnlyAfter() {
        assertThrows(IllegalArgumentException::class.java) { svc.before(ctor) {} }
        assertThrows(IllegalArgumentException::class.java) { svc.replace(ctor) { Outcome.Returned(null) } }
        svc.after(ctor) { log += "a" }
        backend.call(ctor, target) { Outcome.Thrown(IllegalStateException()) }
        assertEquals(emptyList<String>(), log)
    }
}
