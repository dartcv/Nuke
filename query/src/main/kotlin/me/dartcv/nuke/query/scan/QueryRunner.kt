package me.dartcv.nuke.query.scan

import me.dartcv.nuke.query.ClassQuery
import me.dartcv.nuke.query.FieldQuery
import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostField
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.query.MethodsQuery
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.QueryContext
import me.dartcv.nuke.query.QueryEntry
import me.dartcv.nuke.query.QueryNode
import me.dartcv.nuke.query.QueryStatus
import me.dartcv.nuke.query.UndeclaredQueryException
import me.dartcv.nuke.query.cache.CacheSnapshot
import me.dartcv.nuke.query.resolve.Descriptors
import me.dartcv.nuke.query.resolve.Resolver

/** Runs the queries that have no usable cached result. [nodes] must list upstream queries first. */
class QueryRunner(private val nodes: List<QueryNode>, private val resolver: Resolver) {
    init {
        val seen = HashSet<String>()
        for (node in nodes) {
            require(seen.containsAll(node.dependsOn)) { "${node.id} is listed before a query it depends on" }
            require(seen.add(node.id)) { "Duplicate query ${node.id}" }
        }
    }

    /** Queries to run for [identity]; null means the host's code could not be identified, so nothing cached counts. */
    fun missing(snapshot: CacheSnapshot, identity: String?): List<QueryNode> {
        val trusted = identity != null && identity == snapshot.identity
        val missing = HashSet<String>()
        return nodes.filter { node ->
            val entry = snapshot.entries[node.id]
            val stale = !trusted || entry == null || entry.version != node.query.version || entry.status == QueryStatus.PENDING ||
                node.dependsOn.any { it in missing }
            if (stale) missing += node.id
            stale
        }
    }

    /**
     * An entry for every node: cached ones as they are, the others from a scan. A failing query affects only itself and
     * its dependents. A scanner that cannot be opened ends the run, because that says nothing about the queries.
     */
    fun run(
        snapshot: CacheSnapshot,
        identity: String?,
        scanner: () -> Scanner,
        progress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Map<String, QueryEntry> {
        val missing = missing(snapshot, identity).mapTo(HashSet()) { it.id }
        val results = LinkedHashMap<String, QueryEntry>()
        var opened: Scanner? = null
        var done = 0
        progress(done, missing.size)
        try {
            for (node in nodes) {
                if (node.id !in missing) {
                    results[node.id] = snapshot.entries.getValue(node.id)
                    continue
                }
                val failed = node.dependsOn.firstOrNull { results.getValue(it).status != QueryStatus.OK }
                results[node.id] = when {
                    failed != null -> QueryEntry(node.query.version, QueryStatus.DEPENDENCY_FAILED, cause = failed)
                    node.query is HostClass -> reflect(node.query, node.query.className) { resolver.resolve(node.query, emptyList()) }
                    node.query is HostMethod -> reflect(node.query, "${node.query.className}: ${node.query.signature}") { resolver.candidates(node.query) }
                    node.query is HostField -> reflect(node.query, "${node.query.className}: ${node.query.declaration}") { resolver.candidates(node.query) }
                    else -> scan(node, opened ?: scanner().also { opened = it }, results)
                }
                progress(++done, missing.size)
            }
        } finally {
            opened?.close()
        }
        return results
    }

    private inline fun reflect(query: Query, wanted: String, candidates: () -> List<Any>): QueryEntry = try {
        val count = candidates().size
        when (count) {
            0 -> QueryEntry(query.version, QueryStatus.NOT_FOUND, cause = wanted)
            1 -> QueryEntry(query.version, QueryStatus.OK)
            else -> QueryEntry(query.version, QueryStatus.AMBIGUOUS, count = count)
        }
    } catch (e: ReflectiveOperationException) {
        QueryEntry(query.version, QueryStatus.NOT_FOUND, cause = e.toString())
    }

    private fun scan(node: QueryNode, scanner: Scanner, results: Map<String, QueryEntry>): QueryEntry {
        val query = node.query
        val found = try {
            scanner.find(query, Context(node, results)).distinct()
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            return QueryEntry(query.version, QueryStatus.ERROR, cause = t.toString())
        }
        val expected = if (query is MethodsQuery) query.count else 1..1
        if (found.size < expected.first) return QueryEntry(query.version, QueryStatus.NOT_FOUND, count = found.size)
        if (found.size > expected.last) return QueryEntry(query.version, QueryStatus.AMBIGUOUS, count = found.size)
        return try {
            resolver.resolve(query, found)
            QueryEntry(query.version, QueryStatus.OK, found)
        } catch (e: ReflectiveOperationException) {
            QueryEntry(query.version, QueryStatus.RESOLVE_FAILED, cause = e.toString())
        }
    }

    private inner class Context(private val node: QueryNode, private val results: Map<String, QueryEntry>) : QueryContext {
        override fun className(query: ClassQuery): String = Descriptors.className(result(query))
        override fun descriptor(query: MethodQuery): String = result(query)
        override fun descriptor(query: FieldQuery): String = result(query)
        override fun ownerOf(query: MethodQuery): String = Descriptors.member(result(query)).owner
        override fun parametersOf(query: MethodQuery): List<String> = Descriptors.member(result(query)).parameters.orEmpty()
        override fun returnTypeOf(query: MethodQuery): String = Descriptors.member(result(query)).type

        override fun nameOf(query: MethodQuery): String = Descriptors.member(result(query)).name
        override fun superclassOf(query: HostClass): String {
            declared(query)
            return checkNotNull((resolver.resolve(query, emptyList()).single() as Class<*>).superclass) { "${query.className} extends nothing" }.name
        }

        private fun result(query: Query): String = results.getValue(declared(query)).result.single()

        private fun declared(query: Query): String {
            val id = nodes.firstOrNull { it.query === query }?.id
            if (id == null || id !in node.dependsOn) {
                throw UndeclaredQueryException("${node.id} uses ${id ?: query.javaClass.name} without @DependsOn")
            }
            return id
        }
    }
}
