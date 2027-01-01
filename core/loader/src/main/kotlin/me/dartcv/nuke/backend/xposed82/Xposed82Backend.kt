package me.dartcv.nuke.backend.xposed82

import me.dartcv.nuke.runtime.hook.BackendBinding
import me.dartcv.nuke.runtime.hook.BackendCallbacks
import me.dartcv.nuke.runtime.hook.BackendFrame
import me.dartcv.nuke.runtime.hook.HookBackend
import me.dartcv.nuke.runtime.hook.HookCapability
import me.dartcv.nuke.runtime.hook.InvocationToken
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.RemovalCapability
import java.lang.reflect.Executable
import java.util.UUID

/** Hook backend over the classic XP82 bridge, which has no call chain: it uses enter/exit. */
class Xposed82Backend(private val driver: Xposed82Driver) : HookBackend {
    override val id: String = "xposed82"
    override val removal: RemovalCapability = RemovalCapability.PHYSICAL

    override fun supports(capability: HookCapability): Boolean = when (capability) {
        HookCapability.BEFORE_AFTER, HookCapability.REPLACE, HookCapability.INVOKE_ORIGINAL -> true
        HookCapability.INTERCEPT -> false
        HookCapability.DEOPTIMIZE -> driver.canDeoptimize
    }

    override fun attach(target: Executable, callbacks: BackendCallbacks): BackendBinding =
        driver.hook(target, Adapter(target, callbacks))

    override fun invokeOriginal(target: Executable, receiver: Any?, args: Array<Any?>): Any? =
        driver.invokeOriginal(target, receiver, args)

    override fun deoptimize(target: Executable): Boolean = driver.deoptimize(target)

    private class Pending(val frame: BackendFrame, val token: InvocationToken)

    private class Adapter(private val target: Executable, private val callbacks: BackendCallbacks) : Xposed82Callbacks {
        private val key = "me.dartcv.nuke.frame." + UUID.randomUUID()

        override fun before(call: Xposed82Invocation) {
            val frame = BackendFrame(target, call.receiver, call.arguments)
            val token = callbacks.enter(frame)
            call.arguments = frame.arguments
            frame.outcome?.let { call.outcome = it }
            call.putState(key, Pending(frame, token))
        }

        override fun after(call: Xposed82Invocation) {
            // Missing when another module returned early before our before ran.
            val pending = call.state(key) as? Pending ?: return
            val frame = pending.frame
            frame.outcome = call.outcome ?: Outcome.Returned(null)
            callbacks.exit(frame, pending.token)
            frame.outcome?.let { call.outcome = it }
        }
    }
}
