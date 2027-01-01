package me.dartcv.nuke.capability.impl

import me.dartcv.nuke.runtime.hook.BackendBinding
import me.dartcv.nuke.runtime.hook.BackendCallbacks
import me.dartcv.nuke.runtime.hook.BackendFrame
import me.dartcv.nuke.runtime.hook.HookBackend
import me.dartcv.nuke.runtime.hook.HookCapability
import me.dartcv.nuke.runtime.hook.HookDispatcher
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.RemovalCapability
import java.lang.reflect.Executable

/** The real dispatcher over methods that only [end] calls. What a callback throws is thrown there. */
class FakeHooks {
    private val attached = mutableMapOf<Executable, BackendCallbacks>()

    private val backend = object : HookBackend {
        override val id = "fake"
        override val removal = RemovalCapability.PHYSICAL
        override fun supports(capability: HookCapability) = capability == HookCapability.BEFORE_AFTER
        override fun attach(target: Executable, callbacks: BackendCallbacks): BackendBinding {
            attached[target] = callbacks
            return object : BackendBinding {
                override fun retire() {
                    attached.remove(target)
                }
            }
        }
        override fun invokeOriginal(target: Executable, receiver: Any?, args: Array<Any?>): Any? = null
        override fun deoptimize(target: Executable) = false
    }

    val service = HookDispatcher(backend) { throw it.error }.serviceFor("test")

    /** Runs the callbacks of one call that ends with [outcome]. */
    fun end(target: Executable, outcome: Outcome, vararg args: Any?) = endOn(null, target, outcome, *args)

    /** The same for a call on [receiver]. */
    fun endOn(receiver: Any?, target: Executable, outcome: Outcome, vararg args: Any?) {
        val callbacks = checkNotNull(attached[target]) { "$target is not hooked" }
        val frame = BackendFrame(target, receiver, arrayOf(*args))
        val token = callbacks.enter(frame)
        if (frame.outcome == null) frame.outcome = outcome
        callbacks.exit(frame, token)
    }
}
