package me.dartcv.nuke.capability.impl

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.Event
import me.dartcv.nuke.capability.client.Call
import me.dartcv.nuke.capability.client.CallOptions
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.CapabilityClient
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.client.EventSubscription
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.generated.capability.impl.GeneratedHandlers
import me.dartcv.nuke.generated.query.GeneratedQueries
import me.dartcv.nuke.host.service.Account
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.query.MethodsQuery
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.SingleClassQuery
import me.dartcv.nuke.query.SingleFieldQuery
import me.dartcv.nuke.query.SingleMethodQuery
import me.dartcv.nuke.query.UndeclaredQueryException
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Method

class FakeHost(var account: Account? = Account("wxid_me", null, emptyList())) : HostServices {
    override fun uid() = account?.uid
    override fun account() = account
}

/**
 * [found] are the results of the queries that this WeChat has: a Class, a Method, a Constructor, a Field or a List of Methods.
 * [owner], the id of a capability or an event, gets only what its class declares, as from the real results.
 */
class FakeQueries(private val found: Map<out Query, Any>, private val owner: String? = null) : QueryResults {
    override fun isAvailable(query: Query) = declared(query) in found
    override fun clazz(query: SingleClassQuery) = result(query) as Class<*>
    override fun method(query: SingleMethodQuery) = result(query) as Method
    override fun constructor(query: SingleMethodQuery) = result(query) as Constructor<*>
    override fun executable(query: SingleMethodQuery) = result(query) as Executable
    override fun field(query: SingleFieldQuery) = result(query) as Field
    @Suppress("UNCHECKED_CAST")
    override fun methods(query: MethodsQuery) = result(query) as List<Method>

    private fun result(query: Query): Any = checkNotNull(found[declared(query)])

    private fun declared(query: Query): Query {
        if (owner != null && IDS.getValue(query) !in NEEDS.getValue(owner)) {
            throw UndeclaredQueryException("$owner uses ${IDS[query]} without declaring it")
        }
        return query
    }

    private companion object {
        val IDS = GeneratedQueries.nodes.associate { it.query to it.id }
        val NEEDS = (GeneratedHandlers.handlers.map { it.id to it.needs } + GeneratedHandlers.sources.map { it.id to it.needs })
            .associate { (id, needs) -> id to (needs.queries + needs.optionalQueries).toSet() }
    }
}

fun methodOf(type: Class<*>, name: String): Method = type.declaredMethods.single { it.name == name && !it.isSynthetic }

class FakeContext(override val caller: Caller = Caller.System) : HandlerContext {
    override var isCanceled = false
    override val caps = object : CapabilityClient {
        override fun <Q : Any, R : Any> newCall(capability: Capability<Q, R>, request: Q, options: CallOptions): Call<R> = error("unused")
        override fun <E : Any> subscribe(event: Event<E>, listener: (E) -> Unit): EventSubscription = error("unused")
    }
}

class RecordingReply<R : Any> : Reply<R> {
    val log = mutableListOf<String>()
    var value: R? = null

    override fun ok(value: R) {
        this.value = value
        log += "ok"
    }

    override fun err(code: ErrorCode, message: String, retryable: Boolean) {
        log += "$code $retryable"
    }

    override fun hostRejected(hostCode: Int, message: String, retryable: Boolean) {
        log += "rejected $hostCode $message"
    }

    override fun fail(error: Throwable) {
        log += "fail ${error.javaClass.simpleName}"
    }
}
