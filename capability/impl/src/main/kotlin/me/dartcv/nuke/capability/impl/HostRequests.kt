package me.dartcv.nuke.capability.impl

import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.hook.Outcome
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Tells how a request ended that WeChat made in a method of its own, which returns before that. For handlers that declare Enqueue
 * and RequestEnd of [MessageQueries]; they call [bootstrap] in their own.
 */
internal class HostRequests(private val hooks: HookService, private val queries: QueryResults) {
    private class Sending(val ctx: HandlerContext, val reply: Reply<*>, val accepted: Int?, val onSuccess: () -> Unit) {
        var isInQueue = false
    }

    private val starting = ThreadLocal<Sending>()

    /** By WeChat's object for the request. */
    private val running = Collections.synchronizedMap(IdentityHashMap<Any, Sending>())

    fun bootstrap() {
        hooks.before(queries.method(MessageQueries.Enqueue)) {
            val sending = starting.get() ?: return@before
            if (sending.isInQueue) return@before
            sending.isInQueue = true
            // A request may end before the method that puts it into the queue returns.
            running[checkNotNull(args[0])] = sending
        }
        hooks.after(queries.method(MessageQueries.Enqueue)) {
            if ((outcome as? Outcome.Returned)?.value == true) return@after
            running.remove(args[0])?.isInQueue = false
        }
        hooks.before(queries.method(MessageQueries.RequestEnd)) {
            val sending = running.remove(args[3]) ?: return@before
            val kind = args[0] as Int
            val code = args[1] as Int
            if (kind == 0 && code == 0 || code == sending.accepted) {
                try {
                    sending.onSuccess()
                } catch (e: Throwable) {
                    return@before sending.reply.fail(e)
                }
            } else {
                sending.reply.hostRejected(code, (args[2] as? String)?.ifBlank { null } ?: "WeChat's servers refused the request or were not reached")
            }
        }
    }

    /**
     * Runs [start], in which WeChat puts its request into the queue on this same thread. [onSuccess] answers on the thread that talks
     * to the server; every other end is answered here. [accepted] is a code other than 0 that the server has for a success. False when
     * WeChat made no request or did not take it, which is for the caller to answer.
     */
    fun send(ctx: HandlerContext, reply: Reply<*>, onSuccess: () -> Unit, accepted: Int? = null, start: () -> Unit): Boolean {
        running.values.removeIf { it.ctx.isCanceled }
        val sending = Sending(ctx, reply, accepted, onSuccess)
        starting.set(sending)
        try {
            start()
        } finally {
            starting.remove()
        }
        return sending.isInQueue
    }
}
