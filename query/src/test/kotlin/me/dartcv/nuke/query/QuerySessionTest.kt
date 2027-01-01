package me.dartcv.nuke.query

import me.dartcv.nuke.host.storage.AtomicFile
import me.dartcv.nuke.query.cache.QueryCache
import me.dartcv.nuke.query.scan.Scanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class QuerySessionTest {
    @get:Rule val tmp = TemporaryFolder()

    private object Owner : ClassQuery(1, {})
    private object Newer : ClassQuery(2, {})

    private val file by lazy { File(tmp.root, "query/cache.json") }
    private val cache by lazy { QueryCache(AtomicFile(file)) }
    private val nodes = listOf(QueryNode("s.Owner", Owner, emptyList()), QueryNode("s.Newer", Newer, emptyList()))
    private val ok = QueryEntry(1, QueryStatus.OK, listOf("Ljava/lang/String;"))

    private fun session(identity: String?, nodes: List<QueryNode> = this.nodes) =
        QuerySession(nodes, javaClass.classLoader!!, { cache }, { identity })

    @Test fun loadsUsableEntriesOnly() {
        cache.save(0, "id", mapOf("s.Owner" to ok, "s.Newer" to ok))
        val session = session("id")
        assertTrue(session.load())
        assertEquals(QueryStatus.OK, session.store.snapshot().entry("s.Owner").status)
        assertEquals(QueryStatus.PENDING, session.store.snapshot().entry("s.Newer").status)
        assertEquals("id", session.identity)
    }

    @Test fun otherOrUnknownCodeLeavesEverythingPending() {
        cache.save(0, "id", mapOf("s.Owner" to ok))
        for (identity in listOf("other", null)) {
            val session = session(identity)
            assertTrue(session.load())
            assertEquals(QueryStatus.PENDING, session.store.snapshot().entry("s.Owner").status)
        }
    }

    @Test fun nothingPendingNeedsNoScan() {
        cache.save(0, "id", mapOf("s.Owner" to ok))
        assertFalse(session("id", nodes.take(1)).load())
    }

    private val states = mutableListOf<ScanState>()
    private var during: () -> Unit = {}
    private var opened = 0

    private fun open(): Scanner {
        opened++
        return object : Scanner {
            override fun find(query: Query, context: QueryContext): List<String> {
                during()
                return if (query === Owner) listOf("Ljava/lang/String;") else emptyList()
            }
            override fun close() = Unit
        }
    }

    private fun loaded(identity: String? = "id") = session(identity).apply {
        load()
        listen { states += it }
    }

    @Test fun scanSavesAndPublishes() {
        val session = loaded()
        assertTrue(session.scan(::open))
        assertEquals(QueryStatus.OK, session.store.snapshot().entry("s.Owner").status)
        assertEquals(QueryStatus.NOT_FOUND, session.store.snapshot().entry("s.Newer").status)
        assertEquals(listOf(0, 1, 2).map { ScanState.Running(it, 2) } + ScanState.Finished(ok = 1, failed = 1), states)
        assertFalse("the next start has everything", session("id").load())
    }

    @Test fun nothingMissingOpensNoScanner() {
        cache.save(0, "id", mapOf("s.Owner" to ok, "s.Newer" to QueryEntry(2, QueryStatus.NOT_FOUND)))
        loaded().scan(::open)
        assertEquals(0, opened)
    }

    @Test fun secondScanWhileRunningIsRefused() {
        val session = loaded()
        val second = mutableListOf<Boolean>()
        during = { second += session.scan(::open) }
        assertTrue(session.scan(::open))
        assertEquals(listOf(false, false), second)
        assertEquals(1, opened)
    }

    @Test fun resetDuringAScanDropsItsResult() {
        val session = loaded()
        during = { session.reset() }
        assertFalse(session.scan(::open))
        assertEquals(QueryStatus.PENDING, session.store.snapshot().entry("s.Owner").status)
        assertEquals(ScanState.Idle, session.state)
        assertEquals(emptyMap<String, QueryEntry>(), cache.read().entries)
    }

    @Test fun resetKeepsResultsUntilTheNextScan() {
        val session = loaded()
        session.scan(::open)
        session.reset()
        assertEquals(QueryStatus.OK, session.store.snapshot().entry("s.Owner").status)
        assertTrue(session.scan(::open))
        assertEquals("everything ran again", 2, opened)
    }

    @Test fun failedScanKeepsCachedResults() {
        cache.save(0, "id", mapOf("s.Owner" to ok))
        val session = loaded()
        assertThrows(UnsatisfiedLinkError::class.java) { session.scan { throw UnsatisfiedLinkError("no dexkit") } }
        assertEquals(ScanState.Failed("java.lang.UnsatisfiedLinkError: no dexkit"), session.state)
        assertEquals(QueryStatus.OK, session.store.snapshot().entry("s.Owner").status)
        assertTrue("a later attempt works", session.scan(::open))
    }

    @Test fun unknownIdentityStillPublishes() {
        val session = loaded(null)
        assertTrue(session.scan(::open))
        assertEquals(QueryStatus.OK, session.store.snapshot().entry("s.Owner").status)
        assertTrue("but is not trusted next time", session(null).load())
    }

    @Test fun noQueriesMeansNoWork() {
        val session = QuerySession(emptyList(), javaClass.classLoader!!, { error("no cache") }, { error("no identity") })
        assertFalse(session.load())
        assertFalse(session.scan { error("no scanner") })
    }
}
