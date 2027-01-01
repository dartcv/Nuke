package me.dartcv.nuke.assembly

import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CapabilityThreadsTest {
    private val threads = CapabilityThreads({ false }, { it() })
    private val got = LinkedBlockingQueue<String>()

    @Test fun hungWorkersHoldUpNothingElse() {
        val release = CountDownLatch(1)
        try {
            repeat(20) { threads.worker { release.await() } }
            threads.callback { got += Thread.currentThread().name }
            assertEquals("nuke-callbacks", got.poll(5, TimeUnit.SECONDS))
            threads.events { got += Thread.currentThread().name }
            assertEquals("nuke-events", got.poll(5, TimeUnit.SECONDS))
            threads.schedule(1) { got += "timer" }
            assertEquals("timer", got.poll(5, TimeUnit.SECONDS))
        } finally {
            release.countDown()
        }
    }

    @Test fun aCancelledTimerDoesNotRun() {
        threads.schedule(50) { got += "late" }()
        assertNull(got.poll(200, TimeUnit.MILLISECONDS))
    }

    @Test fun threadsDoNotKeepTheProcessAlive() {
        val daemon = LinkedBlockingQueue<Boolean>()
        threads.worker { daemon += Thread.currentThread().isDaemon }
        assertTrue(daemon.poll(5, TimeUnit.SECONDS)!!)
    }
}
