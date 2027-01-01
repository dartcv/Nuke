package me.dartcv.nuke.assembly

import me.dartcv.nuke.runtime.diagnostics.FailurePhase
import me.dartcv.nuke.runtime.diagnostics.OwnerType
import me.dartcv.nuke.runtime.hook.HookPhase
import org.junit.Assert.assertEquals
import org.junit.Test

class HookFailuresTest {
    @Test fun ownerTypes() {
        assertEquals(OwnerType.SYSTEM, HookFailures.ownerType("system.lifecycle"))
        assertEquals(OwnerType.FEATURE, HookFailures.ownerType("chat.auto_read"))
    }

    @Test fun phases() = assertEquals(
        listOf(FailurePhase.BEFORE_CALLBACK, FailurePhase.AFTER_CALLBACK, FailurePhase.REPLACE_CALLBACK, FailurePhase.INTERCEPT_CALLBACK),
        HookPhase.entries.map(HookFailures::phase),
    )
}
