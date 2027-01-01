package me.dartcv.nuke.runtime.hook

import java.lang.reflect.Executable
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

// Hooks named by what they do (docs/04 section 3). With several targets, either all are hooked or none; the
// subscription covers them all.

/** Runs [callback] before each of [targets]. */
fun HookService.before(
    vararg targets: Executable,
    priority: Int = HookService.DEFAULT_PRIORITY,
    callback: BeforeFrame.() -> Unit,
): Subscription = each(targets) { before(it, priority, callback) }

/** Runs [callback] after each of [targets], also when the call threw. */
fun HookService.after(
    vararg targets: Executable,
    priority: Int = HookService.DEFAULT_PRIORITY,
    callback: AfterFrame.() -> Unit,
): Subscription = each(targets) { after(it, priority, callback) }

/** Runs [callback] around each of [targets]. */
fun HookService.intercept(vararg targets: Executable, callback: InterceptFrame.() -> Outcome): Subscription =
    each(targets) { intercept(it, callback) }

/** [targets] do not run and return [value]. A value that one of them cannot return is refused here, not at the call. */
fun HookService.forceResult(vararg targets: Executable, value: Any?): Subscription {
    targets.forEach { CallValidation.returned(it, value) }
    return before(*targets) { returnEarly(value) }
}

/** [target] does not run and returns [value]. */
fun HookService.forceResult(target: Executable, value: Any?): Subscription = forceResult(targets = arrayOf(target), value = value)

/** [targets] do not run; those that return an object return null. Refuses methods that return a primitive. */
fun HookService.skip(vararg targets: Executable): Subscription = forceResult(*targets, value = null)

/** Passes what [targets] return through [transform]. It does not run when the call threw. */
inline fun <reified T> HookService.mapResult(
    vararg targets: Executable,
    priority: Int = HookService.DEFAULT_PRIORITY,
    crossinline transform: AfterFrame.(T) -> T,
): Subscription = after(*targets, priority = priority) {
    val returned = outcome as? Outcome.Returned
    if (returned != null) outcome = Outcome.Returned(transform(returned.value as T))
}

/** Argument [index] as [T]. */
inline fun <reified T> CallFrame.arg(index: Int): T = args[index] as T

/** Argument [index], or null when the method has fewer. */
fun Arguments.opt(index: Int): Any? = if (index in 0 until size) this[index] else null

/** Calls this method and keeps what it throws as an outcome, so that a replaced call throws the same. */
fun Method.callForOutcome(receiver: Any?, vararg args: Any?): Outcome = try {
    Outcome.Returned(invoke(receiver, *args))
} catch (e: InvocationTargetException) {
    Outcome.Thrown(e.targetException)
}

private inline fun each(targets: Array<out Executable>, subscribe: (Executable) -> Subscription): Subscription {
    require(targets.isNotEmpty()) { "Nothing to hook" }
    val subscriptions = ArrayList<Subscription>(targets.size)
    try {
        for (target in targets) subscriptions += subscribe(target)
    } catch (t: Throwable) {
        subscriptions.forEach(Subscription::unsubscribe)
        throw t
    }
    return subscriptions.singleOrNull() ?: Subscriptions(subscriptions)
}

private class Subscriptions(private val all: List<Subscription>) : Subscription {
    override val owner: String get() = all.first().owner
    override fun unsubscribe() = all.forEach(Subscription::unsubscribe)
}
