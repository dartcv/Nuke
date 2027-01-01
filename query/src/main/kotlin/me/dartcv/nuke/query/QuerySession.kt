package me.dartcv.nuke.query

import me.dartcv.nuke.query.cache.QueryCache
import me.dartcv.nuke.query.resolve.Resolver
import me.dartcv.nuke.query.scan.QueryRunner
import me.dartcv.nuke.query.scan.Scanner
import java.util.concurrent.atomic.AtomicBoolean

/** What the main process's scan is doing. */
sealed interface ScanState {
    data object Idle : ScanState
    data class Running(val done: Int, val total: Int) : ScanState

    /** Counts cover every query, cached ones included. */
    data class Finished(val ok: Int, val failed: Int) : ScanState
    data class Failed(val error: String) : ScanState
}

/** The queries of one host process: which code it runs, what is cached for it and what can be used. */
class QuerySession(
    private val nodes: List<QueryNode>,
    loader: ClassLoader,
    private val cache: () -> QueryCache,
    private val readIdentity: () -> String?,
) {
    val store = QueryStore(nodes, loader)
    val ids: List<String> = nodes.map { it.id }
    private val runner = QueryRunner(nodes, Resolver(loader))

    /** Identifies the host's code; null before [load] and when it cannot be identified. */
    var identity: String? = null
        private set

    /** Publishes the cached results that are valid for this host. True when some queries still have to be run. */
    fun load(): Boolean {
        // Without queries no file is touched.
        if (nodes.isEmpty()) return false
        identity = readIdentity()
        val snapshot = cache().read()
        val missing = runner.missing(snapshot, identity).mapTo(HashSet()) { it.id }
        store.publish(snapshot.entries.filterKeys { it !in missing })
        return missing.isNotEmpty()
    }

    @Volatile var state: ScanState = ScanState.Idle
        private set
    @Volatile private var listener: (ScanState) -> Unit = {}
    private val scanning = AtomicBoolean()

    /** [listener] hears every change of [state] on the scanning thread. */
    fun listen(listener: (ScanState) -> Unit) {
        this.listener = listener
    }

    /**
     * Runs the queries that have no usable cached result, saves and publishes. Slow; main process only. False when a scan
     * is already running, or when [reset] made this one's results outdated. Rethrows what stopped the scan.
     */
    fun scan(open: () -> Scanner): Boolean {
        if (nodes.isEmpty() || !scanning.compareAndSet(false, true)) return false
        try {
            val snapshot = cache().read()
            val entries = runner.run(snapshot, identity, open) { done, total -> move(ScanState.Running(done, total)) }
            if (!cache().save(snapshot.generation, identity, entries)) {
                move(ScanState.Idle)
                return false
            }
            store.publish(entries)
            val ok = entries.values.count { it.status == QueryStatus.OK }
            move(ScanState.Finished(ok, entries.size - ok))
            return true
        } catch (t: Throwable) {
            move(ScanState.Failed(t.toString()))
            throw t
        } finally {
            scanning.set(false)
        }
    }

    /** Forgets what is cached, so that the next scan runs every query; published results stay until it has finished. */
    fun reset() {
        if (nodes.isNotEmpty()) cache().clear()
    }

    private fun move(next: ScanState) {
        state = next
        listener(next)
    }
}
