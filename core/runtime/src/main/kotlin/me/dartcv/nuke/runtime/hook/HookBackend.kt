package me.dartcv.nuke.runtime.hook

import java.lang.reflect.Executable

enum class HookCapability { BEFORE_AFTER, REPLACE, INTERCEPT, INVOKE_ORIGINAL, DEOPTIMIZE }

enum class RemovalCapability { PHYSICAL, RETAINED }

/** Mutable call state exchanged between a backend and the dispatcher. */
class BackendFrame(val target: Executable, var receiver: Any?, arguments: Array<Any?>) {
    var arguments: Array<Any?> = arguments.copyOf()

    /** Null while the original has not run and no callback has decided the result. */
    var outcome: Outcome? = null
}

interface InvocationToken

interface BackendCallbacks {
    /** Before stage for backends without a call chain (including replace). */
    fun enter(frame: BackendFrame): InvocationToken

    /** After stage for backends without a call chain. */
    fun exit(frame: BackendFrame, token: InvocationToken)

    /** The whole chain for backends that own a call chain. */
    fun around(frame: BackendFrame, proceed: (Array<Any?>) -> Outcome): Outcome
}

fun interface BackendBinding {
    fun retire()
}

/** Backend SPI; implemented only in :core:loader. */
interface HookBackend {
    val id: String
    val removal: RemovalCapability
    fun supports(capability: HookCapability): Boolean
    fun attach(target: Executable, callbacks: BackendCallbacks): BackendBinding
    fun invokeOriginal(target: Executable, receiver: Any?, args: Array<Any?>): Any?
    fun deoptimize(target: Executable): Boolean
}
