package me.dartcv.nuke.capability.runtime

import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.runtime.diagnostics.LockReason

/** The threads and clocks that the application module lends to the runtime. */
interface Threads {
    val isMain: Boolean

    /** Runs [work] on one of a few threads kept for capabilities. */
    fun worker(work: () -> Unit)

    /** Runs [work], which hands a result to its caller, on a thread that no handler can hold up. */
    fun callback(work: () -> Unit)

    fun main(work: () -> Unit)

    /** Runs [work] on the one thread of events, in order. */
    fun events(work: () -> Unit)

    /** Runs [work] after [delayMs]; the result cancels it. [work] is short. */
    fun schedule(delayMs: Long, work: () -> Unit): () -> Unit

    fun nanoTime(): Long

    fun currentTimeMillis(): Long
}

/** Hears about defects, on any thread; none of these end up with the caller. */
interface RuntimeObserver {
    /** [incompatible] means that the handler does not fit this WeChat, which locks it at once. */
    fun handlerFailed(id: String, error: Throwable, incompatible: Boolean)

    /** The capability [id] went out of service; its reasons say so already. */
    fun locked(id: String, reason: LockReason)

    fun repliedTwice(id: String)

    /** The reply came after a timeout or a cancel. */
    fun repliedLate(id: String)

    fun callbackFailed(caller: Caller, error: Throwable)

    fun listenerFailed(id: String, caller: Caller, error: Throwable)

    /** The event thread did not take work. */
    fun eventsRefused(error: Throwable)

    /** The oldest [count] events made room for newer ones. */
    fun eventsDropped(id: String, count: Int)
}
