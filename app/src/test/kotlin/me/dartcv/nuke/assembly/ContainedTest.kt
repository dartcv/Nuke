package me.dartcv.nuke.assembly

import me.dartcv.nuke.runtime.diagnostics.FailureContext
import me.dartcv.nuke.runtime.diagnostics.FailureRecorder
import me.dartcv.nuke.runtime.diagnostics.OwnerType
import me.dartcv.nuke.runtime.loader.LoaderKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class ContainedTest {
    private val recorder = FailureRecorder(FailureContext("v", "i", LoaderKind.XPOSED82, "b", "p"), executor = Runnable::run)

    @Test fun failureIsRecordedAndReplaced() {
        assertEquals("fallback", recorder.contained("system.boot", "fallback") { throw IOException("disk full") })
        assertEquals(1, recorder.count(OwnerType.SYSTEM, "system.boot"))
        assertEquals("ok", recorder.contained("system.boot", "fallback") { "ok" })
    }
}
