package me.dartcv.nuke.assembly

import me.dartcv.nuke.host.storage.AtomicFile
import me.dartcv.nuke.query.ClassQuery
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.QueryContext
import me.dartcv.nuke.query.QueryNode
import me.dartcv.nuke.query.QuerySession
import me.dartcv.nuke.query.QueryStatus
import me.dartcv.nuke.query.cache.QueryCache
import me.dartcv.nuke.query.scan.Scanner
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class QueryScanTest {
    @get:Rule val tmp = TemporaryFolder()

    private object Owner : ClassQuery(1, {})

    private val session by lazy {
        QuerySession(listOf(QueryNode("s.Owner", Owner, emptyList())), javaClass.classLoader!!, { QueryCache(AtomicFile(File(tmp.root, "c.json"))) }, { "id" })
            .apply { load() }
    }
    private val jobs = ArrayDeque<() -> Unit>()
    private val failures = mutableListOf<Throwable>()
    private var applied = 0
    private var ends = 0
    private var finds = 0
    private var during: () -> Unit = {}
    private var open: () -> Scanner = {
        object : Scanner {
            override fun find(query: Query, context: QueryContext): List<String> {
                finds++
                during()
                return listOf("Ljava/lang/String;")
            }
            override fun close() = Unit
        }
    }
    private val scan by lazy { QueryScan(session, { open() }, { jobs += it }, { applied++ }, { failures += it }, { ends++ }) }

    private fun runJobs() { while (jobs.isNotEmpty()) jobs.removeFirst()() }

    @Test fun appliesTheResults() {
        scan.start()
        assertEquals("nothing runs on the caller's thread", 0, finds)
        runJobs()
        assertEquals(listOf(1, 1), listOf(finds, applied))
        assertEquals(QueryStatus.OK, session.store.snapshot().entry("s.Owner").status)
    }

    @Test fun failureIsReportedAndCanBeRetried() {
        val works = open
        open = { throw UnsatisfiedLinkError() }
        scan.start()
        runJobs()
        assertEquals(1 to 0, failures.size to applied)
        open = works
        scan.start()
        runJobs()
        assertEquals(1, applied)
    }

    @Test fun rescanDuringAScanRunsOnceMoreAfterwards() {
        during = {
            during = {}
            scan.rescan()
            assertEquals("no second job", 0, jobs.size)
        }
        scan.start()
        runJobs()
        assertEquals("the outdated result is not applied", listOf(2, 1), listOf(finds, applied))
        assertEquals(emptyList<Throwable>(), failures)
    }

    @Test fun theEndIsToldOnceWhateverHappened() {
        during = {
            during = {}
            scan.rescan()
        }
        scan.start()
        runJobs()
        assertEquals("one job with two runs", 1, ends)
        open = { throw StackOverflowError() }
        scan.rescan()
        runJobs()
        assertEquals(listOf(2, 1), listOf(ends, failures.size))
    }

    @Test fun rescanRunsEverythingAgain() {
        scan.start()
        runJobs()
        scan.rescan()
        runJobs()
        assertEquals(listOf(2, 2), listOf(finds, applied))
    }
}
