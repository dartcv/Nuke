package me.dartcv.nuke.backend.libxposed102

import me.dartcv.nuke.runtime.hook.HookCapability
import me.dartcv.nuke.runtime.hook.HookDispatcher
import me.dartcv.nuke.runtime.hook.HookFailure
import me.dartcv.nuke.runtime.hook.Outcome
import io.github.libxposed.api.XposedInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Executable
import java.lang.reflect.Proxy

class Libxposed102BackendTest {
    @Suppress("unused")
    class Target {
        fun greet(name: String): String = "hi $name"
    }

    /** Records what the backend asks of the framework. */
    private class FakeFramework(apiVersion: Int = 102) {
        var priority: Int? = null
        var exceptionMode: XposedInterface.ExceptionMode? = null
        var hooker: XposedInterface.Hooker? = null
        var unhooked = 0

        private val handle = proxy<XposedInterface.HookHandle> { _, name, _ ->
            if (name == "unhook") unhooked++ else throw UnsupportedOperationException(name)
            null
        }
        private val builder = proxy<XposedInterface.HookBuilder> { self, name, args ->
            when (name) {
                "setPriority" -> self.also { priority = args[0] as Int }
                "setExceptionMode" -> self.also { exceptionMode = args[0] as XposedInterface.ExceptionMode }
                "intercept" -> handle.also { hooker = args[0] as XposedInterface.Hooker }
                else -> throw UnsupportedOperationException(name)
            }
        }
        val api = proxy<XposedInterface> { _, name, _ ->
            when (name) {
                "getApiVersion" -> apiVersion
                "hook" -> builder
                "deoptimize" -> true
                else -> throw UnsupportedOperationException(name)
            }
        }
    }

    private class FakeChain(
        private val executable: Executable,
        private val thisObject: Any?,
        private val args: List<Any?>,
        private val original: (Array<Any?>) -> Any?,
    ) : XposedInterface.Chain {
        override fun getExecutable(): Executable = executable
        override fun getThisObject(): Any? = thisObject
        override fun getArgs(): List<Any?> = args
        override fun getArg(index: Int): Any? = args[index]
        override fun proceed(): Any? = original(args.toTypedArray())
        override fun proceed(args: Array<Any?>): Any? = original(args)
        override fun proceedWith(thisObject: Any): Any? = throw UnsupportedOperationException()
        override fun proceedWith(thisObject: Any, args: Array<Any?>): Any? = throw UnsupportedOperationException()
    }

    private val greet = Target::class.java.getDeclaredMethod("greet", String::class.java)
    private val target = Target()
    private val failures = mutableListOf<HookFailure>()
    private val framework = FakeFramework()
    private val backend = Libxposed102Backend(framework.api)
    private val svc = HookDispatcher(backend) { failures += it }.serviceFor("feature.a")
    private val hooker get() = framework.hooker!!

    private fun chain(receiver: Any?, vararg args: Any?, original: (Array<Any?>) -> Any?) =
        FakeChain(greet, receiver, args.toList(), original)

    @Test fun interceptRunsTheWholeChain() {
        svc.before(greet) { args[0] = "b" }
        svc.intercept(greet) {
            val o = proceed() as Outcome.Returned
            Outcome.Returned("<${o.value}>")
        }
        assertEquals("<b>", hooker.intercept(chain(target, "x") { a -> a[0] }))
    }

    @Test fun hostExceptionsPassThrough() {
        svc.after(greet) {}
        val boom = IllegalStateException("host")
        assertSame(boom, assertThrows(IllegalStateException::class.java) { hooker.intercept(chain(target, "x") { throw boom }) })
    }

    @Test fun attachUsesPassthroughAndDefaultPriority() {
        svc.before(greet) {}
        assertEquals(XposedInterface.ExceptionMode.PASSTHROUGH, framework.exceptionMode)
        assertEquals(XposedInterface.PRIORITY_DEFAULT, framework.priority)
    }

    @Test fun requiresApi102() {
        assertThrows(IllegalArgumentException::class.java) { Libxposed102Backend(FakeFramework(apiVersion = 101).api) }
    }

    @Test fun everyCapabilityIsSupported() =
        HookCapability.entries.forEach { assertTrue("$it", backend.supports(it)) }
}

private inline fun <reified T> proxy(crossinline handler: (self: T, name: String, args: Array<Any?>) -> Any?): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { self, method, args ->
        @Suppress("UNCHECKED_CAST")
        handler(self as T, method.name, (args ?: emptyArray<Any?>()) as Array<Any?>)
    } as T
