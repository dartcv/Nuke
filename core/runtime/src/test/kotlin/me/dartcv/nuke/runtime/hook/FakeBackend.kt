package me.dartcv.nuke.runtime.hook

import java.lang.reflect.Executable

/** In-memory backend: chain = false behaves like XP82 (enter/exit), chain = true like API 102 (around). */
class FakeBackend(private val chain: Boolean) : HookBackend {
    override val id: String = "fake"
    override val removal: RemovalCapability = RemovalCapability.PHYSICAL
    var attachCount = 0
        private set
    var failNextAttach = false
    private val attached = HashMap<Executable, BackendCallbacks>()

    override fun supports(capability: HookCapability): Boolean = when (capability) {
        HookCapability.INTERCEPT -> chain
        HookCapability.DEOPTIMIZE -> false
        else -> true
    }

    override fun attach(target: Executable, callbacks: BackendCallbacks): BackendBinding {
        if (failNextAttach) {
            failNextAttach = false
            throw IllegalStateException("attach failed")
        }
        attachCount++
        attached[target] = callbacks
        return object : BackendBinding {
            override fun retire() {
                attached.remove(target)
            }
        }
    }

    override fun invokeOriginal(target: Executable, receiver: Any?, args: Array<Any?>): Any? =
        throw UnsupportedOperationException()

    override fun deoptimize(target: Executable): Boolean = false

    fun call(
        target: Executable,
        receiver: Any?,
        vararg args: Any?,
        original: (Array<Any?>) -> Outcome = { Outcome.Returned(null) },
    ): Outcome {
        val callbacks = attached[target] ?: return original(arrayOf(*args))
        val frame = BackendFrame(target, receiver, arrayOf(*args))
        if (chain) return callbacks.around(frame, original)
        val token = callbacks.enter(frame)
        if (frame.outcome == null) frame.outcome = original(frame.arguments)
        callbacks.exit(frame, token)
        return frame.outcome!!
    }
}
