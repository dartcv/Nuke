package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.runtime.Threads
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** The threads of the capability runtime. They start when needed and end when idle. */
internal class CapabilityThreads(private val onMain: () -> Boolean, private val post: (() -> Unit) -> Unit) : Threads {
    private val workers = pool("nuke-capabilities", 4)
    private val callbacks = pool("nuke-callbacks", 1)
    private val events = pool("nuke-events", 1)
    private val timer = ScheduledThreadPoolExecutor(1, daemons("nuke-timeouts")).apply {
        removeOnCancelPolicy = true
        setKeepAliveTime(IDLE_SECONDS, TimeUnit.SECONDS)
        allowCoreThreadTimeOut(true)
    }

    override val isMain: Boolean get() = onMain()
    override fun worker(work: () -> Unit) = workers.execute(work)
    override fun callback(work: () -> Unit) = callbacks.execute(work)
    override fun main(work: () -> Unit) = post(work)
    override fun events(work: () -> Unit) = events.execute(work)

    override fun schedule(delayMs: Long, work: () -> Unit): () -> Unit {
        val task = timer.schedule(work, delayMs, TimeUnit.MILLISECONDS)
        return { task.cancel(false) }
    }

    override fun nanoTime(): Long = System.nanoTime()
    override fun currentTimeMillis(): Long = System.currentTimeMillis()

    private fun pool(name: String, size: Int) =
        ThreadPoolExecutor(size, size, IDLE_SECONDS, TimeUnit.SECONDS, LinkedBlockingQueue(), daemons(name)).apply { allowCoreThreadTimeOut(true) }

    private fun daemons(name: String) = ThreadFactory { Thread(it, name).apply { isDaemon = true } }

    private companion object {
        const val IDLE_SECONDS = 30L
    }
}
