package me.dartcv.nuke.capability.runtime

import me.dartcv.nuke.capability.Contract
import me.dartcv.nuke.capability.HandlerThread
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.client.Call
import me.dartcv.nuke.capability.client.CallOptions
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.CapabilityException
import me.dartcv.nuke.capability.client.CapabilityClient
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.codec.DecodeException
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean

internal const val BLOCKS_MAIN = "execute() would block the main thread; use enqueue()"

/** What the calls of one runtime share. */
internal class Dispatcher(
    val threads: Threads,
    val observer: RuntimeObserver,
    val interceptors: List<Interceptor>,
    /** Records what a handler threw and returns what its caller gets to know. */
    val defect: (String, Throwable) -> CapError,
    val clientFor: (Caller, Set<String>) -> CapabilityClient,
) {
    private val onWorker = ThreadLocal<Boolean>()

    val isWorker: Boolean get() = onWorker.get() == true

    fun worker(work: () -> Unit) = threads.worker {
        onWorker.set(true)
        try {
            work()
        } finally {
            onWorker.remove()
        }
    }

    /** Hands [result] to [callback], neither on the replying thread, which may be WeChat's, nor on a worker, which may hang. */
    fun <R> deliver(caller: Caller, options: CallOptions, callback: (CapResult<R>) -> Unit, result: CapResult<R>) {
        val run = {
            try {
                callback(result)
            } catch (t: Throwable) {
                if (t is VirtualMachineError && t !is StackOverflowError) throw t
                observer.callbackFailed(caller, t)
            }
        }
        if (options.callbackOnMain) threads.main(run) else threads.callback(run)
    }
}

/** One call from its interceptors to its only result (docs/05 section 4). */
internal class RuntimeCall<Q : Any, R : Any, T : Any>(
    private val dispatcher: Dispatcher,
    private val contract: Contract<Q, R>,
    /** Null when the process has none; the availability interceptor has said so before it is needed. */
    private val binding: HandlerBinding?,
    private val caller: Caller,
    private val declared: Set<String>,
    private val options: CallOptions,
    /** Makes the request once the caller is known to be allowed; may throw [DecodeException] or [CapabilityException]. */
    private val request: () -> Q,
    private val convert: (R) -> T,
) : Call<T> {
    private val id = contract.id
    private val threads = dispatcher.threads
    private val lock = Any()
    private var info: CallInfo? = null
    private var deliver: ((CapResult<T>) -> Unit)? = null
    private var result: CapResult<T>? = null
    private var stopTimer: (() -> Unit)? = null
    private val isDone: Boolean get() = synchronized(lock) { result != null }

    override fun execute(): CapResult<T> {
        check(!threads.isMain) { BLOCKS_MAIN }
        val done = CountDownLatch(1)
        start(waits = true) { done.countDown() }
        try {
            done.await()
        } catch (_: InterruptedException) {
            cancel()
            Thread.currentThread().interrupt()
        }
        return synchronized(lock) { result!! }
    }

    override fun enqueue(callback: (CapResult<T>) -> Unit) = start(waits = false) { dispatcher.deliver(caller, options, callback, it) }

    override fun cancel() {
        finish(CapResult.Err(CapError(ErrorCode.CANCELLED, "The call was cancelled")))
    }

    private fun start(waits: Boolean, deliver: (CapResult<T>) -> Unit) {
        val info = CallInfo(contract, caller, declared, threads.nanoTime())
        val early = synchronized(lock) {
            check(this.deliver == null) { "A call runs only once" }
            this.deliver = deliver
            this.info = info
            result
        }
        if (early != null) return deliver(early)
        val request = try {
            for (i in dispatcher.interceptors) i.before(info)?.let {
                finish(CapResult.Err(it))
                return
            }
            request()
        } catch (e: DecodeException) {
            finish(CapResult.Err(CapError(ErrorCode.INVALID_ARGUMENT, e.message!!)))
            return
        } catch (e: CapabilityException) {
            finish(CapResult.Err(e.error))
            return
        } catch (e: Exception) {
            // Not the handler's fault, so it is no reason to lock the capability.
            dispatcher.observer.handlerFailed(id, e, false)
            finish(CapResult.Err(CapError(ErrorCode.INTERNAL, "$id could not be called")))
            return
        }
        try {
            val timeoutMs = minOf(contract.timeoutMs, options.timeoutMs ?: Long.MAX_VALUE, if (caller is Caller.Mcp) MCP_TIMEOUT_MS else Long.MAX_VALUE)
            val stop = threads.schedule(timeoutMs) { timeOut(timeoutMs) }
            if (synchronized(lock) { stopTimer = stop; result != null }) stop()
            when (binding!!.thread) {
                HandlerThread.CALLER -> handle(request)
                HandlerThread.MAIN -> threads.main { handle(request) }
                // A handler that waits for another one keeps its worker; were the other queued, all of them could wait.
                HandlerThread.WORKER -> if (waits && dispatcher.isWorker) handle(request) else dispatcher.worker { handle(request) }
            }
        } catch (t: Throwable) {
            fail(t)
        }
    }

    private fun timeOut(timeoutMs: Long) {
        finish(CapResult.Err(CapError(ErrorCode.TIMEOUT, "$id did not answer within $timeoutMs ms", retryable = contract.risk == Risk.READ)))
    }

    private fun handle(request: Q) {
        if (isDone) return
        try {
            @Suppress("UNCHECKED_CAST")
            (binding!!.handler as Handler<Q, R>).handle(Context(), request, Answer())
        } catch (t: Throwable) {
            fail(t)
        }
    }

    private fun fail(t: Throwable) {
        finish(CapResult.Err(dispatcher.defect(id, t)))
        if (t is VirtualMachineError && t !is StackOverflowError) throw t
    }

    /** False when the call has a result already. */
    private fun finish(result: CapResult<T>): Boolean {
        val deliver = synchronized(lock) {
            if (this.result != null) return false
            this.result = result
            stopTimer?.invoke()
            deliver
        } ?: return true
        val info = info!!
        val elapsed = threads.nanoTime() - info.startedAt
        try {
            for (i in dispatcher.interceptors) i.after(info, result, elapsed)
        } finally {
            deliver(result)
        }
        return true
    }

    private inner class Context : HandlerContext {
        override val caller: Caller get() = this@RuntimeCall.caller
        override val isCanceled: Boolean get() = isDone
        override val caps: CapabilityClient = dispatcher.clientFor(Caller.Capability(id), binding!!.requires)
    }

    private inner class Answer : Reply<R> {
        private val used = AtomicBoolean()

        override fun ok(value: R) = answer {
            try {
                CapResult.Ok(convert(value))
            } catch (e: Exception) {
                CapResult.Err(dispatcher.defect(id, e))
            }
        }

        override fun fail(error: Throwable) {
            if (used.compareAndSet(false, true)) this@RuntimeCall.fail(error) else dispatcher.observer.repliedTwice(id)
        }

        override fun err(code: ErrorCode, message: String, retryable: Boolean) = answer {
            if (code == ErrorCode.INTERNAL) dispatcher.defect(id, IllegalStateException(message))
            CapResult.Err(CapError(code, message, retryable))
        }

        override fun hostRejected(hostCode: Int, message: String, retryable: Boolean) =
            answer { CapResult.Err(CapError(ErrorCode.HOST_REJECTED, message, retryable, hostCode = hostCode)) }

        private fun answer(result: () -> CapResult<T>) {
            if (!used.compareAndSet(false, true)) return dispatcher.observer.repliedTwice(id)
            if (!finish(result())) dispatcher.observer.repliedLate(id)
        }
    }

    private companion object {
        const val MCP_TIMEOUT_MS = 60_000L
    }
}
