package me.dartcv.nuke.capability.runtime

import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.client.CallOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RealThreadsTest {
    private val callbacks = Executors.newSingleThreadExecutor()
    private val pool = Executors.newFixedThreadPool(2)
    private val timer = Executors.newSingleThreadScheduledExecutor()
    private val threads = object : Threads {
        override val isMain = false
        override fun worker(work: () -> Unit) = pool.execute(work)
        override fun callback(work: () -> Unit) = callbacks.execute(work)
        override fun main(work: () -> Unit) = error("unused")
        override fun events(work: () -> Unit) = error("unused")
        override fun schedule(delayMs: Long, work: () -> Unit): () -> Unit {
            val task = timer.schedule(work, delayMs, TimeUnit.MILLISECONDS)
            return { task.cancel(false) }
        }
        override fun nanoTime() = System.nanoTime()
        override fun currentTimeMillis() = 0L
    }

    @After fun stop() {
        pool.shutdownNow()
        callbacks.shutdownNow()
        timer.shutdownNow()
    }

    @Test fun nestedCallsWorkWithEveryWorkerBusy() {
        val both = CountDownLatch(2)
        val inner = Echo("in.ner") { _, q, reply -> reply.ok("$q!") }
        val outer = Echo("out.er", requires = setOf("in.ner")) { ctx, q, reply ->
            both.countDown()
            both.await()
            reply.ok((ctx.caps.newCall(inner, q).execute() as CapResult.Ok).value)
        }
        val client = runtime(inner, outer, threads = threads).clientFor(Caller.System)
        val results = arrayOfNulls<Any>(2)
        List(2) { i -> thread { results[i] = client.newCall(outer, "$i").execute() } }.forEach { it.join(5_000) }
        assertEquals(listOf<Any>(CapResult.Ok("0!"), CapResult.Ok("1!")), results.toList())
    }

    @Test fun hungHandlersDoNotHoldBackTheirTimeouts() {
        val release = CountDownLatch(1)
        val hung = Echo("a.b") { _, _, _ -> release.await() }
        val client = runtime(hung, threads = threads).clientFor(Caller.System)
        val answered = CountDownLatch(2)
        repeat(2) { client.newCall(hung, "x", CallOptions(timeoutMs = 30)).enqueue { answered.countDown() } }
        try {
            assertTrue(answered.await(5, TimeUnit.SECONDS))
        } finally {
            release.countDown()
        }
    }

    @Test fun executeWaitsForTheTimeoutOfASilentHandler() {
        val silent = Echo("a.b") { _, _, _ -> }
        val result = runtime(silent, threads = threads).clientFor(Caller.System).newCall(silent, "x", CallOptions(timeoutMs = 30)).execute()
        assertEquals(ErrorCode.TIMEOUT, (result as CapResult.Err).error.code)
    }

    @Test fun anInterruptedWaitCancels() {
        val silent = Echo("a.b") { _, _, _ -> }
        Thread.currentThread().interrupt()
        val result = runtime(silent, threads = threads).clientFor(Caller.System).newCall(silent, "x").execute()
        assertTrue("the flag is kept", Thread.interrupted())
        assertEquals(ErrorCode.CANCELLED, (result as CapResult.Err).error.code)
    }
}
