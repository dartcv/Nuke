package me.dartcv.nuke.runtime.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HookVerbsTest {
    @Suppress("unused")
    class Target {
        fun greet(name: String): String = "hi $name"
        fun count(): Int = 0
        fun touch() {}
        fun fail(): String = throw IllegalStateException("host")
    }

    private val greet = Target::class.java.getDeclaredMethod("greet", String::class.java)
    private val count = Target::class.java.getDeclaredMethod("count")
    private val touch = Target::class.java.getDeclaredMethod("touch")
    private val fail = Target::class.java.getDeclaredMethod("fail")
    private val target = Target()
    private val log = mutableListOf<String>()
    private val failures = mutableListOf<HookFailure>()
    private val backend = FakeBackend(chain = false)
    private val svc = HookDispatcher(backend) { failures += it }.serviceFor("feature.a")

    @Test fun forceResultReplacesTheCall() {
        svc.forceResult(count, 7)
        assertEquals(Outcome.Returned(7), backend.call(count, target) { log += "orig"; Outcome.Returned(1) })
        assertEquals(emptyList<String>(), log)
    }

    @Test fun aResultTheTargetCannotReturnIsRefusedBeforeHooking() {
        assertThrows(IllegalArgumentException::class.java) { svc.forceResult(count, "seven") }
        assertThrows(IllegalArgumentException::class.java) { svc.skip(greet, count) }
        assertEquals(0, backend.attachCount)
    }

    @Test fun skipTakesSeveralTargetsAndUnsubscribesAll() {
        val subscription = svc.skip(greet, touch)
        assertEquals(Outcome.Returned(null), backend.call(greet, target, "x") { Outcome.Returned("o") })
        backend.call(touch, target) { log += "orig"; Outcome.Returned(null) }
        assertEquals(emptyList<String>(), log)
        subscription.unsubscribe()
        assertEquals(Outcome.Returned("o"), backend.call(greet, target, "x") { Outcome.Returned("o") })
        backend.call(touch, target) { log += "orig"; Outcome.Returned(null) }
        assertEquals(listOf("orig"), log)
    }

    @Test fun oneRefusedTargetLeavesNoneHooked() {
        val constructor = Target::class.java.getDeclaredConstructor()
        assertThrows(IllegalArgumentException::class.java) { svc.before(greet, constructor) { log += "b" } }
        backend.call(greet, target, "x")
        assertEquals(emptyList<String>(), log)
    }

    @Test fun noTargetIsRefused() {
        assertThrows(IllegalArgumentException::class.java) { svc.skip() }
    }

    @Test fun mapResultRewritesAndSeesTheArguments() {
        svc.mapResult<String>(greet) { it + arg<String>(0) }
        assertEquals(Outcome.Returned("ox"), backend.call(greet, target, "x") { Outcome.Returned("o") })
    }

    @Test fun mapResultLeavesAThrownErrorAlone() {
        val error = IllegalStateException("host")
        svc.mapResult<String>(greet) { log += "map"; it }
        assertEquals(Outcome.Thrown(error), backend.call(greet, target, "x") { Outcome.Thrown(error) })
        assertEquals(emptyList<String>(), log)
        assertTrue(failures.isEmpty())
    }

    @Test fun callForOutcomeKeepsWhatTheMethodThrew() {
        assertEquals(Outcome.Returned("hi x"), greet.callForOutcome(target, "x"))
        val thrown = fail.callForOutcome(target) as Outcome.Thrown
        assertSame(IllegalStateException::class.java, thrown.error.javaClass)
        assertEquals("host", thrown.error.message)
    }
}
