package me.dartcv.nuke.capability.runtime

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.HandlerThread
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.client.CallOptions
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.CapabilityClient
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import me.dartcv.nuke.runtime.diagnostics.LockKind
import me.dartcv.nuke.runtime.diagnostics.LockReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CapabilityRuntimeTest {
    private val threads = FakeThreads()
    private val observer = RecordingObserver()
    private val results = mutableListOf<CapResult<String>>()
    private val feature = Caller.Feature("chat.x")

    private fun CapabilityClient.send(echo: Echo, text: String = "hi", options: CallOptions = CallOptions.DEFAULT) =
        newCall(echo, text, options).also { it.enqueue(results::add) }

    private fun run(echo: Echo, times: Int = 1): CapabilityRuntime {
        val rt = runtime(echo, threads = threads, observer = observer)
        repeat(times) {
            rt.clientFor(Caller.System).send(echo)
            threads.runWorkers()
        }
        return rt
    }

    private val codes get() = results.map { (it as? CapResult.Err)?.error?.code }

    @Test fun answersOnAWorker() {
        run(Echo("a.b"))
        assertEquals(listOf<Any>(CapResult.Ok("hi")), results)
        assertTrue("the timer is gone", threads.timers.isEmpty())
    }

    @Test fun handlerAndCallbackThreadsAreChosen() {
        val echo = Echo("a.b", thread = HandlerThread.MAIN)
        val caller = Echo("a.c", thread = HandlerThread.CALLER)
        val rt = runtime(echo, caller, threads = threads)
        rt.clientFor(Caller.System).send(echo, options = CallOptions(callbackOnMain = true))
        assertEquals(listOf(0, 1), listOf(threads.workers.size, threads.mains.size))
        threads.mains.removeFirst()()
        assertTrue("the callback was posted", results.isEmpty() && threads.mains.size == 1)
        threads.mains.removeFirst()()
        rt.clientFor(Caller.System).send(caller)
        threads.runWorkers()
        assertEquals(2, results.size)
    }

    @Test fun aSecondReplyIsDroppedAndReported() {
        run(Echo("a.b") { _, _, reply -> reply.ok("1"); reply.err(ErrorCode.NOT_FOUND, "x") })
        assertEquals(listOf<Any>(CapResult.Ok("1")), results)
        assertEquals(listOf("twice a.b"), observer.log)
    }

    @Test fun timeoutsEndTheCallOnce() {
        lateinit var ctx: HandlerContext
        lateinit var reply: Reply<String>
        run(Echo("a.b") { c, _, r -> ctx = c; reply = r })
        assertFalse(ctx.isCanceled)
        threads.expire()
        threads.runWorkers()
        assertEquals(listOf(ErrorCode.TIMEOUT), codes)
        assertTrue("a read may be tried again", (results.single() as CapResult.Err).error.retryable)
        assertTrue(ctx.isCanceled)
        reply.ok("late")
        threads.runWorkers()
        assertEquals(1, results.size)
        assertEquals(listOf("late a.b"), observer.log)
    }

    @Test fun onlyReadsAreRetryableAfterATimeout() {
        run(Echo("a.b", risk = Risk.WRITE) { _, _, _ -> })
        threads.expire()
        threads.runWorkers()
        assertFalse((results.single() as CapResult.Err).error.retryable)
    }

    @Test fun callersCanOnlyShortenTheTimeout() {
        val echo = Echo("a.b") { _, _, _ -> }
        val client = runtime(echo, threads = threads).clientFor(Caller.System)
        client.send(echo, options = CallOptions(timeoutMs = 5))
        client.send(echo, options = CallOptions(timeoutMs = 99_999))
        assertEquals(listOf(5L, 10_000L), threads.timers.values.toList())
    }

    @Test fun workThatWaitedTooLongDoesNotStart() {
        var started = false
        val echo = Echo("a.b") { _, _, _ -> started = true }
        runtime(echo, threads = threads).clientFor(Caller.System).send(echo)
        threads.expire()
        threads.runWorkers()
        assertFalse(started)
        assertEquals(listOf(ErrorCode.TIMEOUT), codes)
    }

    @Test fun cancelEndsTheCall() {
        val echo = Echo("a.b")
        val client = runtime(echo, threads = threads, observer = observer).clientFor(Caller.System)
        client.send(echo).cancel()
        threads.runWorkers()
        val early = client.newCall(echo, "x")
        early.cancel()
        early.enqueue(results::add)
        threads.runWorkers()
        assertEquals(listOf(ErrorCode.CANCELLED, ErrorCode.CANCELLED), codes)
        assertEquals(emptyList<String>(), observer.log)
        assertThrows(IllegalStateException::class.java) { early.enqueue(results::add) }
    }

    @Test fun executeIsNotForTheMainThread() {
        val echo = Echo("a.b")
        threads.isMain = true
        assertThrows(IllegalStateException::class.java) { runtime(echo, threads = threads).clientFor(Caller.System).newCall(echo, "x").execute() }
        assertThrows(IllegalStateException::class.java) { runtime(threads = threads).clientFor(Caller.System).newCall(echo, "x").execute() }
        assertTrue(threads.workers.isEmpty())
    }

    @Test fun unexpectedErrorsLockAfterThree() {
        val echo = Echo("a.b") { _, _, _ -> error("secret") }
        val rt = run(echo, times = 4)
        assertEquals(listOf(ErrorCode.INTERNAL, ErrorCode.INTERNAL, ErrorCode.INTERNAL, ErrorCode.UNAVAILABLE), codes)
        assertFalse("the text stays in diagnostics", results.toString().contains("secret"))
        assertEquals(List(3) { "failed a.b IllegalStateException false" } + "locked a.b", observer.log)
        assertEquals(LockKind.FAILURE, (results.last() as CapResult.Err).error.lockReasons.single().kind)
        rt.unlock("a.b")
        rt.clientFor(Caller.System).send(echo)
        threads.runWorkers()
        assertEquals(ErrorCode.INTERNAL, codes.last())
    }

    @Test fun oldErrorsDoNotCount() {
        val echo = Echo("a.b") { _, _, reply -> reply.err(ErrorCode.INTERNAL, "x") }
        val rt = runtime(echo, threads = threads, observer = observer)
        repeat(4) {
            rt.clientFor(Caller.System).send(echo)
            threads.runWorkers()
            threads.now += 301_000_000_000
        }
        assertEquals("two within ten minutes each", List(4) { ErrorCode.INTERNAL }, codes)
        assertEquals("an INTERNAL reply is a defect too", 4, observer.log.size)
    }

    @Test fun incompatibleCodeLocksAtOnce() {
        for (error in listOf(NoSuchMethodError("m"), ClassCastException("c"))) {
            results.clear()
            run(Echo("a.b") { _, _, _ -> throw error }, times = 2)
            assertEquals(listOf(ErrorCode.UNAVAILABLE, ErrorCode.UNAVAILABLE), codes)
        }
        assertEquals(listOf("failed a.b NoSuchMethodError true", "locked a.b", "failed a.b ClassCastException true", "locked a.b"), observer.log)
    }

    @Test fun aLockIsToldOnceItHolds() {
        val echo = Echo("a.b") { _, _, reply ->
            reply.ok("fine")
            error("afterwards")
        }
        val rt = runtime(echo, threads = threads, observer = observer)
        observer.onLocked = { rt.lockReasons(it).size }
        repeat(3) { rt.clientFor(Caller.System).send(echo) }
        threads.runWorkers()
        assertEquals("defects count even when the caller got an answer", "locked a.b 1", observer.log.last())
    }

    @Test fun lateFailuresKeepTheirCause() {
        lateinit var reply: Reply<String>
        val rt = run(Echo("a.b") { _, _, r -> reply = r })
        reply.fail(NoSuchFieldError("f"))
        threads.runWorkers()
        assertEquals(listOf(ErrorCode.UNAVAILABLE), codes)
        assertEquals(LockKind.FAILURE, rt.lockReasons("a.b").single().kind)
    }

    @Test fun aFailingPolicyDoesNotLockTheCapability() {
        val echo = Echo("a.b")
        val rt = runtime(echo, threads = threads, observer = observer, callsPerMinute = { throw ClassCastException("policy") })
        repeat(4) { rt.clientFor(Caller.System).send(echo) }
        threads.runWorkers()
        assertEquals(List(4) { ErrorCode.INTERNAL }, codes)
    }

    @Test fun theCauseOfAMissingHandlerIsShown() {
        val reason = LockReason(LockKind.QUERY, "q.X", null)
        val rt = CapabilityRuntime(listOf(Echo("a.b").contract), emptyList(), emptyList(), emptySet(), threads, observer, { listOf(reason) }, { null }, { _, _ -> false }, { _, _, _ -> false })
        assertEquals(listOf(reason), rt.lockReasons("a.b"))
        assertEquals(listOf(reason), rt.eventLockReasons("x.y"))
    }

    @Test fun handlersCanAnswerWithErrors() {
        run(Echo("a.b") { _, _, reply -> reply.hostRejected(120, "muted", retryable = true) })
        val error = (results.single() as CapResult.Err).error
        assertEquals(listOf(ErrorCode.HOST_REJECTED, 120, true), listOf(error.code, error.hostCode, error.retryable))
        assertEquals(emptyList<String>(), observer.log)
    }

    @Test fun unavailableComesBeforeForbiddenAndLimits() {
        val echo = Echo("a.b")
        val reasons = listOf(LockReason(LockKind.QUERY, "q.X", "NOT_FOUND"))
        val rt = runtime(echo, threads = threads, callsPerMinute = { 0 }, availability = { reasons })
        rt.clientFor(feature).send(echo)
        threads.runWorkers()
        val error = (results.single() as CapResult.Err).error
        assertEquals(ErrorCode.UNAVAILABLE to reasons, error.code to error.lockReasons)
        val open = runtime(echo, threads = threads, callsPerMinute = { 0 })
        open.clientFor(feature).send(echo)
        open.clientFor(Caller.System).send(echo)
        open.clientFor(Caller.System).send(Echo("not.here"))
        threads.runWorkers()
        assertEquals(listOf(ErrorCode.FORBIDDEN, ErrorCode.RATE_LIMITED, ErrorCode.UNAVAILABLE), codes.drop(1))
    }

    @Test fun permissionsFollowTheTable() {
        val public = Echo("p.p")
        val admin = Echo("a.a", audience = Audience.ADMIN)
        val secret = Echo("s.s", audience = Audience.UI_ONLY)
        val rt = runtime(public, admin, secret, threads = threads, mcpMayCall = { _, _ -> true })
        val all = setOf("p.p", "a.a", "s.s")
        fun allowed(caller: Caller, declared: Set<String> = emptySet()): List<Boolean> {
            results.clear()
            for (e in listOf(public, admin, secret)) {
                rt.clientFor(caller, declared).send(e)
                threads.runWorkers()
            }
            return codes.map { it == null }
        }
        assertEquals(listOf(true, false, false), allowed(feature, all))
        assertEquals(listOf(false, false, false), allowed(feature))
        assertEquals(listOf(true, true, true), allowed(Caller.Capability("x.y"), all))
        assertEquals(listOf(false, false, false), allowed(Caller.Capability("x.y")))
        assertEquals(listOf(true, true, true), allowed(Caller.WebUi))
        assertEquals(listOf(true, true, true), allowed(Caller.System))
        assertEquals("never a secret", listOf(true, true, false), allowed(Caller.Mcp("t")))
    }

    @Test fun limitsCountPerCallerAndCapability() {
        val a = Echo("a.a")
        val b = Echo("b.b")
        val rt = runtime(a, b, threads = threads, callsPerMinute = { 2 })
        repeat(3) { rt.clientFor(Caller.System).send(a) }
        rt.clientFor(Caller.System).send(b)
        rt.clientFor(Caller.WebUi).send(a)
        threads.runWorkers()
        assertEquals(1, codes.count { it == ErrorCode.RATE_LIMITED })
        threads.now += 60_000_000_000
        rt.clientFor(Caller.System).send(a)
        threads.runWorkers()
        assertEquals(null, codes.last())
    }

    @Test fun theAuditHasNoContents() {
        val echo = Echo("a.b") { _, _, reply -> reply.err(ErrorCode.NOT_FOUND, "private text") }
        val rt = runtime(echo, threads = threads)
        rt.clientFor(feature, setOf("a.b")).send(echo, "private text")
        threads.now += 7_000_000
        threads.runWorkers()
        rt.clientFor(feature).send(echo, "private text")
        val entries = rt.audit.entries()
        assertEquals(listOf(AuditEntry(1_000, feature, "a.b", 7, ErrorCode.NOT_FOUND), AuditEntry(1_000, feature, "a.b", 0, ErrorCode.FORBIDDEN)), entries)
        assertFalse(entries.toString().contains("private"))
    }

    @Test fun theAuditIsBounded() {
        val log = AuditLog(2)
        for (i in 1..3L) log.add(AuditEntry(i, feature, "a.b", 0, null))
        assertEquals(listOf(2L, 3L), log.entries().map { it.time })
    }

    @Test fun aFailingCallbackIsContained() {
        val echo = Echo("a.b")
        runtime(echo, threads = threads, observer = observer).clientFor(feature, setOf("a.b")).newCall(echo, "x").enqueue { error("oops") }
        threads.runWorkers()
        assertEquals(listOf("callback $feature oops"), observer.log)
    }
}
