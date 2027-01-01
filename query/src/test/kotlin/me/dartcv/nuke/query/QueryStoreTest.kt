package me.dartcv.nuke.query

import me.dartcv.nuke.runtime.diagnostics.LockKind
import me.dartcv.nuke.runtime.diagnostics.LockReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class QueryStoreTest {
    private object Owner : ClassQuery(1, {})
    private object Length : MethodQuery(1, {})
    private object New : MethodQuery(1, {})
    private object Known : HostMethod("java.lang.String", "int length()")

    private var loads = 0
    private val loader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> {
            if (name == "java.lang.String") loads++
            return super.loadClass(name, resolve)
        }
    }
    private val store = QueryStore(
        listOf(
            QueryNode("s.Owner", Owner, emptyList()), QueryNode("s.Length", Length, listOf("s.Owner")),
            QueryNode("s.New", New, listOf("s.Length")), QueryNode("s.Known", Known, emptyList()),
        ),
        loader,
    )

    private fun ok(vararg d: String) = QueryEntry(1, QueryStatus.OK, d.toList())
    private val string = "Ljava/lang/String;"

    @Test fun givesDeclaredResults() {
        store.publish(mapOf("s.Owner" to ok(string), "s.Length" to ok("$string->length()I"), "s.New" to ok("$string-><init>()V")))
        val results = store.snapshot().resultsFor("chat.x", listOf("s.Owner", "s.Length", "s.New"))
        assertSame(String::class.java, results.clazz(Owner))
        assertEquals("length", results.method(Length).name)
        assertEquals(0, results.constructor(New).parameterCount)
        assertThrows(IllegalStateException::class.java) { results.method(New) }
        assertThrows(IllegalStateException::class.java) { results.constructor(Length) }
    }

    @Test fun undeclaredResultFails() {
        store.publish(mapOf("s.Owner" to ok(string)))
        val results = store.snapshot().resultsFor("chat.x", listOf("s.Length"))
        assertThrows(UndeclaredQueryException::class.java) { results.clazz(Owner) }
        assertThrows(UndeclaredQueryException::class.java) { results.isAvailable(Owner) }
        assertFalse(results.isAvailable(Length))
        assertThrows(IllegalStateException::class.java) { results.method(Length) }
    }

    @Test fun aSnapshotOutlivesLaterResults() {
        store.publish(mapOf("s.Owner" to ok(string)))
        val snapshot = store.snapshot()
        val results = snapshot.resultsFor("chat.x", listOf("s.Owner"))
        store.publish(emptyMap())
        assertSame(String::class.java, results.clazz(Owner))
        assertEquals(QueryStatus.OK, snapshot.entry("s.Owner").status)
        assertEquals(QueryStatus.PENDING, store.snapshot().entry("s.Owner").status)
    }

    @Test fun missingEntriesArePending() {
        assertEquals(QueryStatus.PENDING, store.snapshot().entry("s.Owner").status)
        assertEquals(listOf(LockReason(LockKind.QUERY, "s.Owner", "PENDING")), store.snapshot().reasons("s.Owner"))
    }

    @Test fun reasonsEndAtTheRoot() {
        store.publish(
            mapOf(
                "s.Owner" to QueryEntry(1, QueryStatus.AMBIGUOUS, count = 3),
                "s.Length" to QueryEntry(1, QueryStatus.DEPENDENCY_FAILED, cause = "s.Owner"),
                "s.New" to QueryEntry(1, QueryStatus.DEPENDENCY_FAILED, cause = "s.Length"),
                "s.Known" to QueryEntry(Known.version, QueryStatus.NOT_FOUND, cause = "no method"),
            ),
        )
        assertEquals(
            listOf(
                LockReason(LockKind.QUERY, "s.New", "DEPENDENCY_FAILED"), LockReason(LockKind.QUERY, "s.Length", "DEPENDENCY_FAILED"),
                LockReason(LockKind.QUERY, "s.Owner", "AMBIGUOUS: 3 matches"),
            ),
            store.snapshot().reasons("s.New"),
        )
        assertEquals(listOf(LockReason(LockKind.QUERY, "s.Known", "NOT_FOUND: no method")), store.snapshot().reasons("s.Known"))
    }

    @Test fun damagedCausesDoNotLoop() {
        store.publish(
            mapOf(
                "s.Owner" to QueryEntry(1, QueryStatus.DEPENDENCY_FAILED, cause = "s.Length"),
                "s.Length" to QueryEntry(1, QueryStatus.DEPENDENCY_FAILED, cause = "s.Owner"),
                "s.New" to QueryEntry(1, QueryStatus.DEPENDENCY_FAILED, cause = "gone"),
            ),
        )
        assertEquals(2, store.snapshot().reasons("s.Owner").size)
        assertEquals(1, store.snapshot().reasons("s.New").size)
    }

    @Test fun resolvedOncePerProcess() {
        store.publish(mapOf("s.Owner" to ok(string)))
        assertEquals("nothing is loaded before it is needed", 0, loads)
        repeat(3) { store.snapshot().resultsFor("chat.x", listOf("s.Owner")).clazz(Owner) }
        assertEquals(1, loads)
    }

    @Test fun staleResultBecomesResolveFailed() {
        store.publish(mapOf("s.Owner" to ok("Lno/Such;"), "s.Length" to ok()))
        assertEquals(QueryStatus.RESOLVE_FAILED, store.snapshot().entry("s.Owner").status)
        assertTrue(store.snapshot().reasons("s.Owner").single().detail!!.contains("no.Such"))
        assertEquals("an OK entry without a result is unusable", QueryStatus.RESOLVE_FAILED, store.snapshot().entry("s.Length").status)
        store.publish(mapOf("s.Owner" to ok(string)))
        assertEquals(QueryStatus.OK, store.snapshot().entry("s.Owner").status)
    }
}
