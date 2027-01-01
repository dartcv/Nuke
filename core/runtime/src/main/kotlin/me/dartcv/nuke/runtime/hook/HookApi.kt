package me.dartcv.nuke.runtime.hook

import java.lang.reflect.Executable

/** Result of a hooked call: a returned value (null for void) or a thrown error. */
sealed interface Outcome {
    data class Returned(val value: Any?) : Outcome
    data class Thrown(val error: Throwable) : Outcome
}

/** Validity of a frame: only on the calling thread and only during the callback. */
internal class FrameGuard {
    private val thread: Thread = Thread.currentThread()

    @Volatile
    private var valid = true

    fun check() {
        check(valid) { "Hook frame used after its callback returned" }
        check(Thread.currentThread() === thread) { "Hook frame used on another thread" }
    }

    fun invalidate() {
        valid = false
    }
}

/** Arguments of a hooked call, validated against the target's parameter types. */
class Arguments internal constructor(
    private val target: Executable,
    internal val values: Array<Any?>,
    private val guard: FrameGuard,
    private val writable: Boolean,
) {
    val size: Int
        get() {
            guard.check()
            return values.size
        }

    operator fun get(index: Int): Any? {
        guard.check()
        return values[index]
    }

    operator fun set(index: Int, value: Any?) {
        guard.check()
        check(writable) { "Arguments are read-only in this phase" }
        CallValidation.argument(target, index, value)
        values[index] = value
    }
}

interface CallFrame {
    val target: Executable
    val receiver: Any?
    val args: Arguments
}

interface BeforeFrame : CallFrame {
    fun returnEarly(value: Any?)
    fun throwEarly(error: Throwable)
}

interface AfterFrame : CallFrame {
    var outcome: Outcome
}

interface InterceptFrame : CallFrame {
    /** Runs the rest of the chain; at most once per frame. */
    fun proceed(): Outcome
}

interface Subscription {
    val owner: String

    /** Idempotent. */
    fun unsubscribe()
}

interface HookService {
    fun before(target: Executable, priority: Int = DEFAULT_PRIORITY, callback: BeforeFrame.() -> Unit): Subscription
    fun after(target: Executable, priority: Int = DEFAULT_PRIORITY, callback: AfterFrame.() -> Unit): Subscription
    fun replace(target: Executable, callback: CallFrame.() -> Outcome): Subscription
    fun intercept(target: Executable, callback: InterceptFrame.() -> Outcome): Subscription
    fun supports(capability: HookCapability): Boolean

    companion object {
        const val DEFAULT_PRIORITY = 50
    }
}

enum class HookPhase { BEFORE, AFTER, REPLACE, INTERCEPT }

data class HookFailure(val owner: String, val target: Executable, val phase: HookPhase, val error: Throwable)

/** Receives callback failures. Implementations must not throw. */
fun interface HookFailureSink {
    fun report(failure: HookFailure)
}
