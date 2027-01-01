package me.dartcv.nuke.backend.lsplant

import me.dartcv.nuke.runtime.hook.BackendBinding
import me.dartcv.nuke.runtime.hook.BackendCallbacks
import me.dartcv.nuke.runtime.hook.BackendFrame
import me.dartcv.nuke.runtime.hook.HookBackend
import me.dartcv.nuke.runtime.hook.HookCapability
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.RemovalCapability
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** What the backend needs of LSPlant; replaced by a fake in tests. */
interface LsplantDriver {
    /** Makes calls of [target] go to [LsplantBridge.invoke]. Returns the method that runs the original, null when refused. */
    fun hook(target: Executable, bridge: LsplantBridge): Method?
    fun deoptimize(target: Executable): Boolean
}

/** Hook backend of the Zygisk entry. A Hook stays installed to the end of the process, since a call may be on its way in. */
class LsplantBackend(private val driver: LsplantDriver) : HookBackend {
    private val bridges = HashMap<Executable, LsplantBridge>()

    override val id: String = "lsplant"
    override val removal: RemovalCapability = RemovalCapability.RETAINED

    override fun supports(capability: HookCapability): Boolean = true

    override fun attach(target: Executable, callbacks: BackendCallbacks): BackendBinding = synchronized(bridges) {
        val known = bridges[target]
        val bridge = known ?: LsplantBridge(target)
        bridge.attach(callbacks)
        if (known == null) {
            bridge.install(driver)
            bridges[target] = bridge
        }
        BackendBinding { bridge.detach(callbacks) }
    }

    override fun invokeOriginal(target: Executable, receiver: Any?, args: Array<Any?>): Any? {
        require(target is Method) { "invokeOriginal supports methods only: $target" }
        val bridge = synchronized(bridges) { bridges[target] }
        return call(bridge?.original() ?: target.apply { isAccessible = true }, receiver, args)
    }

    override fun deoptimize(target: Executable): Boolean = driver.deoptimize(target)
}

/** Receives the calls of one hooked method. LSPlant calls [invoke] by name; app/proguard-rules.pro keeps it. */
class LsplantBridge internal constructor(private val target: Executable) {
    private val isStatic = Modifier.isStatic(target.modifiers)

    @Volatile private var backup: Method? = null

    @Volatile private var callbacks: BackendCallbacks? = null

    /**
     * Other threads may call the target before its backup is known; they wait in [original]. The callbacks must be
     * attached already, or those calls would miss them.
     */
    @Synchronized
    internal fun install(driver: LsplantDriver) {
        backup = checkNotNull(driver.hook(target, this)) { "LSPlant refused to hook $target" }.apply { isAccessible = true }
    }

    internal fun original(): Method = backup ?: synchronized(this) { checkNotNull(backup) { "$target is being hooked" } }

    @Synchronized
    internal fun attach(callbacks: BackendCallbacks) {
        check(this.callbacks == null) { "$target is attached already" }
        this.callbacks = callbacks
    }

    @Synchronized
    internal fun detach(callbacks: BackendCallbacks) {
        if (this.callbacks === callbacks) this.callbacks = null
    }

    /** [args] starts with the receiver unless the target is static. */
    fun invoke(args: Array<Any?>): Any? {
        val original = original()
        val receiver = if (isStatic) null else args[0]
        val arguments = if (isStatic) args else args.copyOfRange(1, args.size)
        val callbacks = callbacks ?: return call(original, receiver, arguments)
        val outcome = callbacks.around(BackendFrame(target, receiver, arguments)) { changed ->
            try {
                Outcome.Returned(call(original, receiver, changed))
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

private fun call(method: Method, receiver: Any?, args: Array<Any?>): Any? = try {
    method.invoke(receiver, *args)
} catch (e: InvocationTargetException) {
    throw e.targetException
}
