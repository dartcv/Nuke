package me.dartcv.nuke.assembly

import me.dartcv.nuke.query.QuerySession
import me.dartcv.nuke.query.scan.Scanner

/**
 * Runs the main process's scans, one at a time, on [background]. [onResults] is told on that thread about new results;
 * a scan that failed goes to [onFailure] and is tried again at the next start or rescan. [onEnd] follows either.
 */
internal class QueryScan(
    private val session: QuerySession,
    private val open: () -> Scanner,
    private val background: (() -> Unit) -> Unit,
    private val onResults: () -> Unit,
    private val onFailure: (Throwable) -> Unit,
    private val onEnd: () -> Unit,
) {
    private val lock = Any()
    private var running = false
    private var again = false

    /** Runs the missing queries; during a scan, once more after it. */
    fun start() {
        synchronized(lock) {
            if (running) {
                again = true
                return
            }
            running = true
        }
        background(::run)
    }

    /** Runs every query again. Present results stay in use until then. */
    fun rescan() {
        session.reset()
        start()
    }

    private fun run() {
        do {
            try {
                if (session.scan(open)) onResults()
            } catch (t: Throwable) {
                // Thread-ending errors must not leave a scan marked as running.
                if (t is VirtualMachineError && t !is StackOverflowError) {
                    synchronized(lock) { running = false }
                    throw t
                }
                onFailure(t)
            }
        } while (continues())
        onEnd()
    }

    private fun continues(): Boolean = synchronized(lock) {
        running = again
        again = false
        running
    }
}
