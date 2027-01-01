package me.dartcv.nuke.runtime.diagnostics

import me.dartcv.nuke.runtime.loader.LoaderKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

class FailureRecorderTest {
    private val ctx = FailureContext("9.1.0", "pending", LoaderKind.XPOSED82, "0.1.0+1-abc", "com.tencent.mm")
    private val written = mutableListOf<FailureRecord>()
    private val recorder = FailureRecorder(ctx, clock = { 7L }, executor = Executor { it.run() })

    @Test fun firstFailurePerSubjectIsRecordedThenCounted() {
        recorder.attach { written += it }
        assertTrue(recorder.record(OwnerType.FEATURE, "chat.x", FailurePhase.INSTALL, IllegalStateException("a")))
        assertFalse(recorder.record(OwnerType.FEATURE, "chat.x", FailurePhase.INSTALL, IllegalStateException("b")))
        assertEquals(2, recorder.count(OwnerType.FEATURE, "chat.x"))
        assertEquals("a", written.single().message)
        assertEquals(7L, written.single().timestamp)
        assertEquals("java.lang.IllegalStateException", written.single().errorClass)
    }

    @Test fun longTextIsTruncated() {
        recorder.attach { written += it }
        recorder.record(OwnerType.SYSTEM, "s", FailurePhase.STARTUP, RuntimeException("m".repeat(5000)))
        assertEquals(FailureRecorder.MESSAGE_LIMIT, written.single().message!!.length)
        assertTrue(written.single().stackTrace.length <= FailureRecorder.STACK_LIMIT)
    }

    @Test fun recordsBeforeAttachAreReplayedInOrder() {
        recorder.record(OwnerType.SYSTEM, "a", FailurePhase.STARTUP, RuntimeException())
        recorder.record(OwnerType.SYSTEM, "b", FailurePhase.STARTUP, RuntimeException())
        recorder.attach { written += it }
        assertEquals(listOf("a", "b"), written.map { it.ownerId })
    }

    @Test fun lockingFailureIsRecordedAfterAHarmlessOne() {
        recorder.attach { written += it }
        recorder.record(OwnerType.FEATURE, "a.x", FailurePhase.UNINSTALL, RuntimeException())
        recorder.record(OwnerType.FEATURE, "a.x", FailurePhase.BEFORE_CALLBACK, RuntimeException())
        recorder.record(OwnerType.FEATURE, "a.x", FailurePhase.AFTER_CALLBACK, RuntimeException())
        assertEquals(listOf(FailurePhase.UNINSTALL, FailurePhase.BEFORE_CALLBACK), written.map { it.phase })
    }

    @Test fun forgottenSubjectIsRecordedAgain() {
        recorder.attach { written += it }
        fun fail(id: String) = recorder.record(OwnerType.FEATURE, id, FailurePhase.INSTALL, RuntimeException())
        fail("a.x"); fail("a.y")
        recorder.forget(OwnerType.FEATURE, "a.x")
        fail("a.x"); fail("a.y")
        assertEquals(listOf("a.x", "a.y", "a.x"), written.map { it.ownerId })
        recorder.forget()
        fail("a.y")
        assertEquals(4, written.size)
    }

    @Test fun failingWriterIsSwallowed() {
        recorder.attach { error("disk") }
        recorder.record(OwnerType.SYSTEM, "a", FailurePhase.STARTUP, RuntimeException())
    }

    @Test fun contextIsReadWhenRecording() {
        recorder.attach { written += it }
        recorder.context = ctx.copy(hostVersion = "9.2.0")
        recorder.record(OwnerType.SYSTEM, "a", FailurePhase.STARTUP, RuntimeException())
        assertEquals("9.2.0", written.single().hostVersion)
    }

    @Test fun defaultExecutorIsTheDaemonThread() {
        val latch = CountDownLatch(1)
        var name = ""
        var daemon = false
        diagnosticsExecutor().execute {
            name = Thread.currentThread().name
            daemon = Thread.currentThread().isDaemon
            latch.countDown()
        }
        latch.await(5, TimeUnit.SECONDS)
        assertEquals("nuke-diagnostics", name)
        assertTrue(daemon)
    }
}
