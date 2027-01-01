package me.dartcv.nuke.backend.libxposed102

import me.dartcv.nuke.runtime.hook.BackendBinding
import me.dartcv.nuke.runtime.hook.BackendCallbacks
import me.dartcv.nuke.runtime.hook.BackendFrame
import me.dartcv.nuke.runtime.hook.HookBackend
import me.dartcv.nuke.runtime.hook.HookCapability
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.RemovalCapability
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

/** Hook backend over libxposed API 102, whose interceptor chain maps onto [BackendCallbacks.around]. */
class Libxposed102Backend(private val framework: XposedInterface) : HookBackend {
    init {
        require(framework.apiVersion >= XposedInterface.API_102) { "libxposed API ${framework.apiVersion} is older than 102" }
    }

    override val id: String = "libxposed102"
    override val removal: RemovalCapability = RemovalCapability.PHYSICAL

    override fun supports(capability: HookCapability): Boolean = true

    override fun attach(target: Executable, callbacks: BackendCallbacks): BackendBinding {
        // PASSTHROUGH: the dispatcher isolates callback errors itself, and host exceptions must surface unchanged.
        val handle = framework.hook(target)
            .setPriority(XposedInterface.PRIORITY_DEFAULT)
            .setExceptionMode(XposedInterface.ExceptionMode.PASSTHROUGH)
            .intercept(Hooker(target, callbacks))
        return object : BackendBinding {
            private val retired = AtomicBoolean()

            override fun retire() {
                if (retired.compareAndSet(false, true)) handle.unhook()
            }
        }
    }

    override fun invokeOriginal(target: Executable, receiver: Any?, args: Array<Any?>): Any? {
        require(target is Method) { "invokeOriginal supports methods only: $target" }
        return try {
            framework.getInvoker(target).setType(XposedInterface.Invoker.Type.ORIGIN).invoke(receiver, *args)
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
    }

    override fun deoptimize(target: Executable): Boolean = framework.deoptimize(target)

    // Named rather than a lambda, so that app/proguard-rules.pro can keep it whole.
    internal class Hooker(private val target: Executable, private val callbacks: BackendCallbacks) : XposedInterface.Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            check(chain.executable == target) { "Hooker for $target received ${chain.executable}" }
            val frame = BackendFrame(target, chain.thisObject, chain.args.toTypedArray())
            val outcome = callbacks.around(frame) { args ->
                try {
                    Outcome.Returned(chain.proceed(args))
                } catch (t: Throwable) {
                    Outcome.Thrown(t)
                }
            }
            return when (outcome) {
                is Outcome.Returned -> if (target is Constructor<*>) null else outcome.value
                is Outcome.Thrown -> throw outcome.error
            }
        }
    }
}
