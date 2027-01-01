package me.dartcv.nuke.backend.xposed82

import me.dartcv.nuke.runtime.hook.BackendBinding
import me.dartcv.nuke.runtime.hook.HookCapability
import me.dartcv.nuke.runtime.hook.HookDispatcher
import me.dartcv.nuke.runtime.hook.HookFailure
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.RemovalCapability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Executable

class Xposed82BackendTest {
    @Suppress("unused")
    class Target {
        fun greet(name: String): String = "hi $name"
    }

    /** Behaves like the classic bridge: before, the original unless a result was set, then after. */
    private class FakeXposed82Driver : Xposed82Driver {
        lateinit var callbacks: Xposed82Callbacks
        override val canDeoptimize = false

        override fun hook(target: Executable, callbacks: Xposed82Callbacks): BackendBinding {
            this.callbacks = callbacks
            return object : BackendBinding {
                override fun retire() {}
            }
        }

        override fun invokeOriginal(target: Executable, receiver: Any?, args: Array<Any?>): Any? = null
        override fun deoptimize(target: Executable): Boolean = false

        fun run(receiver: Any?, args: Array<Any?>, original: (Array<Any?>) -> Outcome): Outcome {
            val call = FakeCall(receiver, args)
            callbacks.before(call)
            if (call.outcome == null) call.outcome = original(call.arguments)
            callbacks.after(call)
            return call.outcome!!
        }

        fun runAfterOnly(receiver: Any?, args: Array<Any?>, outcome: Outcome) {
            val call = FakeCall(receiver, args)
            call.outcome = outcome
            callbacks.after(call)
        }
    }

    private class FakeCall(override val receiver: Any?, override var arguments: Array<Any?>) : Xposed82Invocation {
        override var outcome: Outcome? = null
        private val extras = HashMap<String, Any?>()
        override fun putState(key: String, value: Any?) {
            extras[key] = value
        }

        override fun state(key: String): Any? = extras[key]
    }

    private val greet = Target::class.java.getDeclaredMethod("greet", String::class.java)
    private val target = Target()
    private val failures = mutableListOf<HookFailure>()
    private val driver = FakeXposed82Driver()
    private val backend = Xposed82Backend(driver)
    private val svc = HookDispatcher(backend) { failures += it }.serviceFor("feature.a")

    @Test fun beforeAndAfterRunThroughTheDispatcher() {
        svc.before(greet) { args[0] = "b" }
        svc.after(greet) { outcome = Outcome.Returned("${(outcome as Outcome.Returned).value}!") }
        assertEquals(Outcome.Returned("b!"), driver.run(target, arrayOf("x")) { a -> Outcome.Returned(a[0]) })
    }

    @Test fun earlyReturnSkipsTheOriginal() {
        svc.before(greet) { returnEarly("early") }
        assertEquals(Outcome.Returned("early"), driver.run(target, arrayOf("x")) { error("original ran") })
    }

    @Test fun capabilities() {
        assertFalse(backend.supports(HookCapability.INTERCEPT))
        assertTrue(backend.supports(HookCapability.REPLACE))
        assertEquals(RemovalCapability.PHYSICAL, backend.removal)
        assertEquals("xposed82", backend.id)
    }

    @Test fun afterWithoutOurBeforeIsIgnored() {
        svc.after(greet) { error("must not run") }
        driver.runAfterOnly(target, arrayOf("x"), Outcome.Returned("o"))
        assertEquals(emptyList<HookFailure>(), failures)
    }
}
