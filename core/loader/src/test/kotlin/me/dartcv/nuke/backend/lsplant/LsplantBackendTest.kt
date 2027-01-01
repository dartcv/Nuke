package me.dartcv.nuke.backend.lsplant

import me.dartcv.nuke.runtime.hook.BackendCallbacks
import me.dartcv.nuke.runtime.hook.BackendFrame
import me.dartcv.nuke.runtime.hook.InvocationToken
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.RemovalCapability
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@Suppress("unused") // Called through reflection.
class LsplantBackendTest {
    class Target(private val name: String) {
        fun greet(other: String): String = "$name greets $other"
        fun fail(): Unit = throw IOException("original")

        companion object {
            @JvmStatic fun twice(value: Int): Int = value * 2
        }
    }

    /** LSPlant gives a generated method that runs the original; without a trampoline, the target itself will do. */
    private class Driver : LsplantDriver {
        val bridges = mutableListOf<LsplantBridge>()
        var whileHooking: (LsplantBridge) -> Unit = {}
        var refuse = false

        override fun hook(target: Executable, bridge: LsplantBridge): Method? {
            whileHooking(bridge)
            if (refuse) return null
            bridges += bridge
            return target as Method
        }

        override fun deoptimize(target: Executable): Boolean = true
    }

    private class Around(private val body: (BackendFrame, (Array<Any?>) -> Outcome) -> Outcome) : BackendCallbacks {
        override fun enter(frame: BackendFrame): InvocationToken = error("unused")
        override fun exit(frame: BackendFrame, token: InvocationToken) = error("unused")
        override fun around(frame: BackendFrame, proceed: (Array<Any?>) -> Outcome): Outcome = body(frame, proceed)
    }

    private val driver = Driver()
    private val backend = LsplantBackend(driver)
    private val greet = Target::class.java.getMethod("greet", String::class.java)
    private val twice = Target::class.java.getMethod("twice", Int::class.javaPrimitiveType)
    private val target = Target("a")

    @Test fun receiverAndArgumentsAreSeparated() {
        val frames = mutableListOf<BackendFrame>()
        val callbacks = Around { frame, proceed -> frames += frame; proceed(frame.arguments) }
        backend.attach(greet, callbacks)
        backend.attach(twice, callbacks)
        assertEquals("a greets b", driver.bridges[0].invoke(arrayOf(target, "b")))
        assertEquals(6, driver.bridges[1].invoke(arrayOf(3)))
        assertSame(target, frames[0].receiver)
        assertArrayEquals(arrayOf("b"), frames[0].arguments)
        assertNull(frames[1].receiver)
        assertArrayEquals(arrayOf<Any?>(3), frames[1].arguments)
    }

    @Test fun argumentsAndResultCanBeChanged() {
        backend.attach(greet, Around { _, proceed ->
            Outcome.Returned((proceed(arrayOf("c")) as Outcome.Returned).value.toString() + "!")
        })
        assertEquals("a greets c!", driver.bridges[0].invoke(arrayOf(target, "b")))
    }

    @Test fun exceptionsStayWhatTheyAre() {
        val fail = Target::class.java.getMethod("fail")
        var seen: Outcome? = null
        backend.attach(fail, Around { frame, proceed -> proceed(frame.arguments).also { seen = it } })
        val thrown = assertThrows(IOException::class.java) { driver.bridges[0].invoke(arrayOf(target)) }
        assertEquals("original", thrown.message)
        assertSame(thrown, (seen as Outcome.Thrown).error)
    }

    @Test fun aRetiredHookRunsTheOriginalAndIsUsedAgain() {
        val binding = backend.attach(twice, Around { _, _ -> Outcome.Returned(1) })
        val bridge = driver.bridges.single()
        assertEquals(1, bridge.invoke(arrayOf(3)))
        binding.retire()
        assertEquals(6, bridge.invoke(arrayOf(3)))
        backend.attach(twice, Around { _, _ -> Outcome.Returned(2) })
        assertEquals(1, driver.bridges.size)
        assertEquals(2, bridge.invoke(arrayOf(3)))
        binding.retire()
        assertEquals("an old binding ends only itself", 2, bridge.invoke(arrayOf(3)))
        assertEquals(RemovalCapability.RETAINED, backend.removal)
    }

    @Test fun oneAttachmentAtATime() {
        backend.attach(twice, Around { _, _ -> Outcome.Returned(1) })
        assertThrows(IllegalStateException::class.java) { backend.attach(twice, Around { _, _ -> Outcome.Returned(2) }) }
        assertEquals(1, driver.bridges.single().invoke(arrayOf(3)))
    }

    @Test fun aRefusedHookLeavesNothing() {
        driver.refuse = true
        assertThrows(IllegalStateException::class.java) { backend.attach(twice, Around { _, _ -> Outcome.Returned(1) }) }
        driver.refuse = false
        backend.attach(twice, Around { _, _ -> Outcome.Returned(1) })
        assertEquals(1, driver.bridges.single().invoke(arrayOf(3)))
    }

    @Test fun theOriginalCanBeCalled() {
        assertEquals("not hooked", 6, backend.invokeOriginal(twice, null, arrayOf(3)))
        backend.attach(twice, Around { _, _ -> Outcome.Returned(1) })
        assertEquals(6, backend.invokeOriginal(twice, null, arrayOf(3)))
        assertThrows(IOException::class.java) { backend.invokeOriginal(Target::class.java.getMethod("fail"), target, emptyArray()) }
    }

    @Test fun aCallDuringInstallationWaits() {
        val called = CountDownLatch(1)
        var result: Any? = null
        var caller: Thread? = null
        driver.whileHooking = { bridge ->
            caller = thread {
                called.countDown()
                result = bridge.invoke(arrayOf(3))
            }
            assertTrue(called.await(5, TimeUnit.SECONDS))
            Thread.sleep(50)
            assertNull(result)
        }
        backend.attach(twice, Around { _, proceed -> proceed(arrayOf(5)) })
        caller!!.join(5_000)
        assertEquals(10, result)
    }
}
