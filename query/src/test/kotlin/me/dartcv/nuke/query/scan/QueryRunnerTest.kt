package me.dartcv.nuke.query.scan

import me.dartcv.nuke.query.ClassQuery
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
import me.dartcv.nuke.query.cache.CacheSnapshot
import me.dartcv.nuke.query.resolve.Resolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class QueryRunnerTest {
    private object Owner : ClassQuery(1, {})
    private object Length : MethodQuery(1, {})
    private object Upper : MethodQuery(2, {})
    private object Many : MethodsQuery(1, 2..3, {})
    private object KnownClass : HostClass("java.lang.String")
    private object KnownMethod : HostMethod("java.lang.String", "int length()")
    private object KnownField : HostField("java.lang.String", "static java.util.Comparator CASE_INSENSITIVE_ORDER")
    private object LostClass : HostClass("no.Such")
    private object LostMethod : HostMethod("java.lang.String", "int nope()")
    private object LostField : HostField("java.lang.String", "int nope")

    private val string = "Ljava/lang/String;"
    private val length = "$string->length()I"
    private val upper = "$string->toUpperCase()$string"
    private val found = mutableMapOf<Query, (QueryContext) -> List<String>>(
        Owner to { listOf(string) }, Length to { listOf(length) }, Upper to { listOf(upper) },
    )
    private val scanned = mutableListOf<Query>()
    private var opened = 0
    private var closed = 0
    private val scanner = {
        opened++
        object : Scanner {
            override fun find(query: Query, context: QueryContext): List<String> {
                scanned += query
                return found.getValue(query)(context)
            }
            override fun close() { closed++ }
        }
    }

    private val owner = QueryNode("s.Owner", Owner, emptyList())
    private val len = QueryNode("s.Length", Length, listOf("s.Owner"))
    private val up = QueryNode("s.Upper", Upper, listOf("s.Length"))
    private val empty = CacheSnapshot(null, 0, emptyMap())

    private fun runner(vararg nodes: QueryNode) = QueryRunner(nodes.toList(), Resolver(javaClass.classLoader!!))
    private fun run(vararg nodes: QueryNode, from: CacheSnapshot = empty) = runner(*nodes).run(from, "id", scanner)
    private fun ok(version: Int, vararg result: String) = QueryEntry(version, QueryStatus.OK, result.toList())

    @Test fun scansInDependencyOrder() {
        found[Length] = { listOf(if (it.className(Owner) == "java.lang.String") length else "") }
        val steps = mutableListOf<Pair<Int, Int>>()
        val result = runner(owner, len, up).run(empty, "id", scanner) { done, total -> steps += done to total }
        assertEquals(mapOf("s.Owner" to ok(1, string), "s.Length" to ok(1, length), "s.Upper" to ok(2, upper)), result)
        assertEquals(listOf(Owner, Length, Upper), scanned)
        assertEquals(listOf(0 to 3, 1 to 3, 2 to 3, 3 to 3), steps)
        assertEquals(1 to 1, opened to closed)
    }

    @Test fun nodesOutOfOrderAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { runner(len, owner) }
    }

    @Test fun onlyMissingEntriesAreScanned() {
        val cached = CacheSnapshot("id", 1, mapOf("s.Owner" to ok(1, string), "s.Length" to ok(1, length), "s.Upper" to ok(1, "old")))
        assertEquals(ok(2, upper), run(owner, len, up, from = cached)["s.Upper"])
        assertEquals(listOf<Query>(Upper), scanned)
        val failed = cached.copy(entries = mapOf("s.Owner" to QueryEntry(1, QueryStatus.NOT_FOUND)))
        assertEquals(emptyList<QueryNode>(), runner(owner).missing(failed, "id"))
        val pending = cached.copy(entries = mapOf("s.Owner" to QueryEntry(1, QueryStatus.PENDING)))
        assertEquals(listOf(owner), runner(owner).missing(pending, "id"))
    }

    @Test fun changedUpstreamRescansDownstream() {
        val cached = CacheSnapshot("id", 1, mapOf("s.Owner" to ok(9, string), "s.Length" to ok(1, length), "s.Upper" to ok(2, upper)))
        assertEquals(listOf(owner, len, up), runner(owner, len, up).missing(cached, "id"))
    }

    @Test fun ambiguousIsNeverResolved() {
        found[Length] = { listOf(length, upper) }
        assertEquals(QueryEntry(1, QueryStatus.AMBIGUOUS, count = 2), run(owner, len)["s.Length"])
        found[Length] = { listOf(length, length) }
        assertEquals("the same match twice is one", ok(1, length), run(owner, len)["s.Length"])
    }

    @Test fun countOutsideRangeFails() {
        val many = QueryNode("s.Many", Many, emptyList())
        fun status(n: Int): QueryEntry {
            found[Many] = { listOf(length, upper, "$string->trim()$string", "$string->isEmpty()Z").take(n) }
            return run(many).getValue("s.Many")
        }
        assertEquals(QueryStatus.NOT_FOUND, status(0).status)
        assertEquals(QueryEntry(1, QueryStatus.NOT_FOUND, count = 1), status(1))
        assertEquals(QueryStatus.OK, status(2).status)
        assertEquals(QueryEntry(1, QueryStatus.AMBIGUOUS, count = 4), status(4))
    }

    @Test fun failureNamesTheRootCause() {
        found[Owner] = { emptyList() }
        val result = run(owner, len, up)
        assertEquals(QueryEntry(1, QueryStatus.DEPENDENCY_FAILED, cause = "s.Owner"), result["s.Length"])
        assertEquals(QueryEntry(2, QueryStatus.DEPENDENCY_FAILED, cause = "s.Length"), result["s.Upper"])
        assertEquals(listOf<Query>(Owner), scanned)
    }

    @Test fun oneThrowingQueryIsContained() {
        found[Owner] = { throw NoClassDefFoundError("x") }
        val other = QueryNode("s.Upper", Upper, emptyList())
        val result = run(owner, other)
        assertEquals(QueryEntry(1, QueryStatus.ERROR, cause = "java.lang.NoClassDefFoundError: x"), result["s.Owner"])
        assertEquals(QueryStatus.OK, result.getValue("s.Upper").status)
    }

    @Test fun exhaustionIsNotContained() {
        found[Owner] = { throw OutOfMemoryError() }
        assertThrows(OutOfMemoryError::class.java) { run(owner) }
        assertEquals(1, closed)
    }

    @Test fun unusableScannerEndsTheRun() {
        assertThrows(UnsatisfiedLinkError::class.java) { runner(owner).run(empty, "id", { throw UnsatisfiedLinkError() }) }
    }

    @Test fun undeclaredContextAccessFails() {
        found[Upper] = { listOf(it.className(Owner)) }
        val entry = run(owner, len, up).getValue("s.Upper")
        assertEquals(QueryStatus.ERROR, entry.status)
        val cause = entry.cause.orEmpty()
        assertTrue(cause, "UndeclaredQueryException" in cause && "s.Owner" in cause)
    }

    @Test fun upstreamResultsLeadToOthers() {
        val known = QueryNode("s.KnownClass", KnownClass, emptyList())
        val both = QueryNode("s.Upper", Upper, listOf("s.Length", "s.KnownClass"))
        found[Upper] = { context ->
            assertEquals(listOf("length", "int", "java.lang.Object"), listOf(context.nameOf(Length), context.returnTypeOf(Length), context.superclassOf(KnownClass)))
            listOf(upper)
        }
        assertEquals(QueryStatus.OK, run(owner, len, known, both).getValue("s.Upper").status)
        val undeclared = run(owner, len, known, up).getValue("s.Upper")
        assertEquals(QueryStatus.ERROR, undeclared.status)
        assertTrue(undeclared.cause, "s.KnownClass" in undeclared.cause.orEmpty())
    }

    @Test fun knownClassesNeedNoScanner() {
        val known = listOf(KnownClass, KnownMethod, KnownField)
        val lost = listOf(LostClass, LostMethod, LostField)
        val result = run(*(known + lost).map { QueryNode("s.${it.javaClass.simpleName}", it, emptyList()) }.toTypedArray())
        for (query in known) assertEquals(ok(query.version), result["s.${query.javaClass.simpleName}"])
        for (query in lost) assertEquals(QueryStatus.NOT_FOUND, result.getValue("s.${query.javaClass.simpleName}").status)
        assertEquals(0, opened)
    }

    @Test fun unresolvableResultIsResolveFailed() {
        found[Owner] = { listOf("Lno/Such;") }
        val entry = run(owner, len).getValue("s.Owner")
        assertEquals(QueryStatus.RESOLVE_FAILED, entry.status)
        val cause = entry.cause.orEmpty()
        assertTrue(cause, "no.Such" in cause)
    }

    @Test fun unknownIdentityRescansAll() {
        val cached = CacheSnapshot(null, 1, mapOf("s.Owner" to ok(1, string)))
        assertEquals(listOf(owner), runner(owner).missing(cached, null))
        assertEquals(listOf(owner), runner(owner).missing(cached.copy(identity = "other"), "id"))
    }

    @Test fun droppedQueriesLeaveTheCache() {
        val cached = CacheSnapshot("id", 1, mapOf("s.Owner" to ok(1, string), "s.Gone" to ok(1, length)))
        assertEquals(setOf("s.Owner"), run(owner, from = cached).keys)
        assertEquals(0, opened)
    }
}
