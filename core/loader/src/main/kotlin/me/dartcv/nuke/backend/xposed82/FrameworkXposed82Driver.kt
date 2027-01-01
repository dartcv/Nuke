package me.dartcv.nuke.backend.xposed82

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import me.dartcv.nuke.runtime.hook.BackendBinding
import me.dartcv.nuke.runtime.hook.Outcome
import java.lang.reflect.Executable
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

internal class FrameworkXposed82Driver : Xposed82Driver {
    private val deoptimizer: Method? by lazy {
        try {
            XposedBridge::class.java.getDeclaredMethod("deoptimizeMethod", Member::class.java)
        } catch (_: ReflectiveOperationException) {
            null
        } catch (_: LinkageError) {
            null
        }
    }

    override val canDeoptimize: Boolean get() = deoptimizer != null

    override fun hook(target: Executable, callbacks: Xposed82Callbacks): BackendBinding {
        val handle = XposedBridge.hookMethod(target, MethodHook(callbacks))
        return object : BackendBinding {
            private val retired = AtomicBoolean()

            override fun retire() {
                if (retired.compareAndSet(false, true)) handle.unhook()
            }
        }
    }

    override fun invokeOriginal(target: Executable, receiver: Any?, args: Array<Any?>): Any? =
        try {
            XposedBridge.invokeOriginalMethod(target, receiver, args)
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }

    override fun deoptimize(target: Executable): Boolean {
        val method = deoptimizer ?: return false
        method.invoke(null, target)
        return true
    }

    // Named rather than anonymous: R8 cannot see the compileOnly XC_MethodHook and would strip the overrides
    // of an anonymous subclass. Kept whole by app/proguard-rules.pro.
    internal class MethodHook(private val callbacks: Xposed82Callbacks) : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) = callbacks.before(Invocation(param))

        override fun afterHookedMethod(param: MethodHookParam) = callbacks.after(Invocation(param))
    }

    private class Invocation(private val param: XC_MethodHook.MethodHookParam) : Xposed82Invocation {
        override val receiver: Any? get() = param.thisObject
        override var arguments: Array<Any?>
            get() = param.args
            set(value) {
                param.args = value
            }
        override var outcome: Outcome?
            get() = if (param.hasThrowable()) Outcome.Thrown(param.throwable) else Outcome.Returned(param.result)
            set(value) {
                when (value) {
                    is Outcome.Returned -> param.result = value.value
                    is Outcome.Thrown -> param.throwable = value.error
                    null -> error("Cannot reset a framework call to pending")
                }
            }

        override fun putState(key: String, value: Any?) = param.setObjectExtra(key, value)

        override fun state(key: String): Any? = param.getObjectExtra(key)
    }
}
