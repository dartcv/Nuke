package me.dartcv.nuke.capability.impl.payment

import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.SingleMethodQuery
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.hook.after
import me.dartcv.nuke.runtime.hook.before
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Puts requests of WeChat Pay into WeChat's queue and tells how they ended. WeChat gives a request the server's [answers] only when
 * the server agreed, and tells the queue about the end in any case.
 */
internal class PaymentQueue(private val hooks: HookService, private val queries: QueryResults, private vararg val answers: SingleMethodQuery) {
    /** [answer] is null when the server refused or was not reached. */
    class End(val kind: Int, val code: Int, val text: String?, val answer: JSONObject?) {
        /** Whether the server has seen the request for certain; otherwise nobody knows what it did. */
        val isAnswered: Boolean get() = kind == OK || kind == SERVER || kind == REFUSED

        /** What WeChat would have shown to the user. */
        val message: String get() = text?.ifBlank { null } ?: "WeChat Pay refused without a reason ($kind, $code)"
        val hostCode: Int get() = if (code != 0) code else kind
    }

    private class Waiting(val onEnd: (End) -> Unit) {
        @Volatile var answer: JSONObject? = null
    }

    /** By WeChat's request, which has no equality of its own. */
    private val waiting = ConcurrentHashMap<Any, Waiting>()

    fun bootstrap() {
        for (query in answers) hooks.before(queries.method(query)) {
            // Some get the answer of a server that refused, too.
            if (args[0] == 0) receiver?.let(waiting::get)?.answer = args[2] as JSONObject?
        }
        // Once WeChat is through with the request, since the next one may be sent from here.
        hooks.after(queries.method(MessageQueries.RequestEnd)) {
            val call = args[3]?.let(waiting::remove) ?: return@after
            call.onEnd(End(args[0] as Int, args[1] as Int, args[2] as String?, call.answer))
        }
    }

    /** [onEnd] runs on a thread of WeChat's. What it throws goes to the [reply], which also learns when WeChat does not take the request. */
    fun send(request: Any, reply: Reply<*>, onEnd: (End) -> Unit) {
        waiting[request] = Waiting { end ->
            try {
                onEnd(end)
            } catch (t: Throwable) {
                reply.fail(t)
            }
        }
        val taken = try {
            Members.invoke(queries.method(MessageQueries.Enqueue), Members.invoke(queries.method(MessageQueries.Queue), null), request) as Boolean
        } catch (t: Throwable) {
            waiting.remove(request)
            throw t
        }
        if (!taken && waiting.remove(request) != null) reply.err(ErrorCode.NOT_READY, "WeChat did not take the request", retryable = true)
    }

    private companion object {
        /** Kinds of errors, as WeChat counts them; the last is its payment requests' own. */
        const val OK = 0
        const val SERVER = 4
        const val REFUSED = 1000
    }
}
