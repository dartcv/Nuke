package me.dartcv.nuke.runtime.diagnostics

import me.dartcv.nuke.runtime.log.Log
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Turns failures into records (docs/11 section 3): the first failure of a subject in this process becomes a record,
 * later ones only count. A locking failure is still recorded after one that does not lock. The failing thread never touches storage: records go to the writer on [executor].
 */
class FailureRecorder(
    @Volatile var context: FailureContext,
    private val clock: () -> Long = System::currentTimeMillis,
    private val executor: Executor = diagnosticsExecutor(),
) {
    private data class Subject(val ownerType: OwnerType, val ownerId: String, val locks: Boolean)

    private val counts = ConcurrentHashMap<Subject, AtomicInteger>()
    private val lock = Any()
    private var writer: ((FailureRecord) -> Unit)? = null
    private val pending = ArrayDeque<FailureRecord>()

    /** True when the failure became a record. */
    fun record(ownerType: OwnerType, ownerId: String, phase: FailurePhase, error: Throwable): Boolean {
        val counter = counts.computeIfAbsent(Subject(ownerType, ownerId, phase.locks)) { AtomicInteger() }
        if (counter.incrementAndGet() > 1) return false
        val ctx = context
        val record = FailureRecord(
            ownerType = ownerType,
            ownerId = ownerId,
            phase = phase,
            errorClass = error.javaClass.name,
            message = error.message?.take(MESSAGE_LIMIT),
            stackTrace = error.stackTraceToString().take(STACK_LIMIT),
            timestamp = clock(),
            hostVersion = ctx.hostVersion,
            hostIdentity = ctx.hostIdentity,
            loader = ctx.loader,
            moduleBuild = ctx.moduleBuild,
            process = ctx.process,
        )
        synchronized(lock) {
            val target = writer
            if (target == null) {
                if (pending.size < PENDING_LIMIT) pending.addLast(record)
            } else {
                deliver(target, record)
            }
        }
        return true
    }

    fun count(ownerType: OwnerType, ownerId: String): Int =
        listOf(true, false).sumOf { counts[Subject(ownerType, ownerId, it)]?.get() ?: 0 }

    /** After records were cleared: the next failure of the matching subjects is recorded again. */
    fun forget(ownerType: OwnerType? = null, ownerId: String? = null) {
        counts.keys.removeIf { (ownerType == null || it.ownerType == ownerType) && (ownerId == null || it.ownerId == ownerId) }
    }

    /** Sets the writer and hands it the records made before, in order. */
    fun attach(writer: (FailureRecord) -> Unit) = synchronized(lock) {
        this.writer = writer
        while (pending.isNotEmpty()) deliver(writer, pending.removeFirst())
    }

    private fun deliver(writer: (FailureRecord) -> Unit, record: FailureRecord) {
        executor.execute {
            try {
                writer(record)
            } catch (t: Throwable) {
                if (t is VirtualMachineError) throw t
                Log.w("failure record not written: ${record.ownerType} ${record.ownerId}", t)
            }
        }
    }

    companion object {
        const val MESSAGE_LIMIT = 2000
        const val STACK_LIMIT = 16000
        const val THREAD_NAME = "nuke-diagnostics"
        private const val PENDING_LIMIT = 200
    }
}

/** The single daemon thread that writes diagnostics. */
fun diagnosticsExecutor(): Executor = Executors.newSingleThreadExecutor { task ->
    Thread(task, FailureRecorder.THREAD_NAME).apply { isDaemon = true }
}
