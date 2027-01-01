package me.dartcv.nuke.query

import me.dartcv.nuke.query.resolve.Resolver
import me.dartcv.nuke.runtime.diagnostics.LockKind
import me.dartcv.nuke.runtime.diagnostics.LockReason
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap

/** This process's query results; [publish] replaces them all at once. Any thread. */
class QueryStore(nodes: List<QueryNode>, loader: ClassLoader) {
    private val catalog = QuerySnapshot.Catalog(nodes, Resolver(loader))

    @Volatile private var current = QuerySnapshot(catalog, emptyMap())

    /** Queries without an entry are PENDING. */
    fun publish(entries: Map<String, QueryEntry>) {
        current = QuerySnapshot(catalog, entries.toMap())
    }

    /** The present results. A decision that asks more than once must use one snapshot: a scan may publish in between. */
    fun snapshot(): QuerySnapshot = current
}

/** Results that never change; they are resolved when first needed, once. */
class QuerySnapshot internal constructor(private val catalog: Catalog, private val entries: Map<String, QueryEntry>) {
    internal class Catalog(nodes: List<QueryNode>, val resolver: Resolver) {
        val byId = nodes.associateBy { it.id }
        val ids = nodes.associateTo(IdentityHashMap()) { it.query to it.id }
    }

    private class Resolved(val entry: QueryEntry, val objects: List<Any>)

    private val resolved = ConcurrentHashMap<String, Resolved>()

    /** The entry of [id]; an OK one is confirmed against the host's classes and may turn out to be RESOLVE_FAILED. */
    fun entry(id: String): QueryEntry = resolved(id).entry

    /** Why [id] is not available, from the query itself to the root; empty when it is. */
    fun reasons(id: String): List<LockReason> {
        val reasons = mutableListOf<LockReason>()
        val seen = HashSet<String>()
        var next: String? = id
        while (next != null && next in catalog.byId && seen.add(next)) {
            val entry = entry(next)
            if (entry.status == QueryStatus.OK) break
            val upstream = entry.cause.takeIf { entry.status == QueryStatus.DEPENDENCY_FAILED }
            val detail = when {
                upstream != null -> null
                entry.cause != null -> entry.cause
                entry.count > 0 -> "${entry.count} matches"
                else -> null
            }
            reasons += LockReason(LockKind.QUERY, next, if (detail == null) entry.status.name else "${entry.status}: $detail")
            next = upstream
        }
        return reasons
    }

    /** The results that [owner] may use: only those of the [declared] query ids. */
    fun resultsFor(owner: String, declared: List<String>): QueryResults = Results(owner, declared.toSet())

    private fun resolved(id: String): Resolved {
        val node = requireNotNull(catalog.byId[id]) { "Unknown query: $id" }
        resolved[id]?.let { return it }
        val entry = entries[id] ?: QueryEntry(node.query.version, QueryStatus.PENDING)
        // Two threads may both resolve; they get equal objects, and the first ones stay.
        val result = if (entry.status == QueryStatus.OK) resolve(node.query, entry) else Resolved(entry, emptyList())
        return resolved.putIfAbsent(id, result) ?: result
    }

    private fun resolve(query: Query, entry: QueryEntry): Resolved = try {
        val objects = catalog.resolver.resolve(query, entry.result)
        if (objects.isEmpty()) throw ReflectiveOperationException("The cached result is empty")
        Resolved(entry, objects)
    } catch (e: ReflectiveOperationException) {
        Resolved(QueryEntry(entry.version, QueryStatus.RESOLVE_FAILED, cause = e.toString()), emptyList())
    }

    private inner class Results(private val owner: String, private val declared: Set<String>) : QueryResults {
        override fun isAvailable(query: Query): Boolean = resolved(id(query)).entry.status == QueryStatus.OK
        override fun clazz(query: SingleClassQuery): Class<*> = single(query)
        override fun method(query: SingleMethodQuery): Method = single(query)
        override fun constructor(query: SingleMethodQuery): Constructor<*> = single(query)
        override fun executable(query: SingleMethodQuery): Executable = single(query)
        override fun field(query: SingleFieldQuery): Field = single(query)
        override fun methods(query: MethodsQuery): List<Method> = objects(query).map { cast(query, it) }

        private fun id(query: Query): String = catalog.ids[query]?.takeIf { it in declared }
            ?: throw UndeclaredQueryException("$owner uses ${catalog.ids[query] ?: query.javaClass.name} without declaring it")

        private fun objects(query: Query): List<Any> {
            val result = resolved(id(query))
            check(result.entry.status == QueryStatus.OK) { "Query ${id(query)} is ${result.entry.status}" }
            return result.objects
        }

        private inline fun <reified T> single(query: Query): T = cast(query, objects(query).single())

        private inline fun <reified T> cast(query: Query, value: Any): T =
            checkNotNull(value as? T) { "Query ${id(query)} found ${value.javaClass.simpleName} $value, not a ${T::class.java.simpleName}" }
    }
}
