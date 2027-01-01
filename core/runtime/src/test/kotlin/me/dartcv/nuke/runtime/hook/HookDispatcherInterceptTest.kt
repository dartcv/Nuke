package me.dartcv.nuke.runtime.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HookDispatcherInterceptTest {
    @Suppress("unused")
    class Target {
        fun greet(name: String): String = "hi $name"
    }

    private val greet = Target::class.java.getDeclaredMethod("greet", String::class.java)
    private val target = Target()
    private val log = mutableListOf<String>()
    private val failures = mutableListOf<HookFailure>()
    private val backend = FakeBackend(chain = true)
    private val svc = HookDispatcher(backend) { failures += it }.serviceFor("feature.a")

    @Test fun interceptWrapsOriginalWithProceed() {
        svc.intercept(greet) {
            args[0] = "changed"
            val o = proceed()
            Outcome.Returned("[${(o as Outcome.Returned).value}]")
        }
        assertEquals(Outcome.Returned("[changed]"), backend.call(greet, target, "x") { a -> Outcome.Returned(a[0]) })
    }

    @Test fun interceptsNestInRegistrationOrder() {
        svc.intercept(greet) { log += "i1>"; proceed().also { log += "<i1" } }
        svc.intercept(greet) { log += "i2>"; proceed().also { log += "<i2" } }
        backend.call(greet, target, "x") { log += "orig"; Outcome.Returned(null) }
        assertEquals(listOf("i1>", "i2>", "orig", "<i2", "<i1"), log)
    }

    @Test fun interceptCanSkipProceed() {
        svc.intercept(greet) { Outcome.Returned("cached") }
        assertEquals(Outcome.Returned("cached"), backend.call(greet, target, "x") { log += "orig"; Outcome.Returned("o") })
        assertEquals(emptyList<String>(), log)
    }

    @Test fun proceedTwiceFails() {
        svc.intercept(greet) { proceed(); proceed() }
        assertEquals(Outcome.Returned("o"), backend.call(greet, target, "x") { Outcome.Returned("o") })
        assertTrue(failures.single().error is IllegalStateException)
    }

    @Test fun interceptUnsupportedOnBackendFails() {
        val plain = HookDispatcher(FakeBackend(chain = false)) {}.serviceFor("feature.a")
        assertFalse(plain.supports(HookCapability.INTERCEPT))
        val e = assertThrows(UnsupportedOperationException::class.java) { plain.intercept(greet) { proceed() } }
        assertTrue(e.message!!.contains("fake"))
    }

    @Test fun beforeAndAfterWrapIntercepts() {
        svc.before(greet) { log += "b" }
        svc.after(greet) { log += "a" }
        svc.intercept(greet) { log += "i>"; proceed().also { log += "<i" } }
        backend.call(greet, target, "x") { log += "orig"; Outcome.Returned(null) }
        assertEquals(listOf("b", "i>", "orig", "<i", "a"), log)
    }

    @Test fun interceptErrorBeforeProceedIsSkipped() {
        svc.intercept(greet) { error("boom") }
        assertEquals(Outcome.Returned("o"), backend.call(greet, target, "x") { Outcome.Returned("o") })
        assertEquals(HookPhase.INTERCEPT, failures.single().phase)
    }

    @Test fun replaceIsInnermost() {
        svc.intercept(greet) { log += "i>"; proceed().also { log += "<i" } }
        svc.replace(greet) { log += "r"; Outcome.Returned("r") }
        assertEquals(Outcome.Returned("r"), backend.call(greet, target, "x") { log += "orig"; Outcome.Returned("o") })
        assertEquals(listOf("i>", "r", "<i"), log)
    }
}
