package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.SystemQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class NoStorageWarningTest {
    @Suppress("unused")
    private class Host {
        fun freeBytes(): Long = error("runs")
    }

    @Test fun whatWasFoundBeforeIsForgotten() {
        HostState.warned = true
        HostState.noMessages = true
        val freeBytes = Host::class.java.getDeclaredMethod("freeBytes")
        val scope = FakeScope(mapOf(SystemQueries.FreeBytes to freeBytes, SystemQueries.StorageState to HostState::class.java)).install(NoStorageWarning)
        assertEquals(listOf(false, false, 7L), listOf(HostState.warned, HostState.noMessages, HostState.threshold))
        assertEquals(true, scope.call(freeBytes) as Long > 1_000_000_000_000)
    }
}

/** As WeChat keeps it: static fields, not all of them flags. */
private object HostState {
    @JvmField var warned = false
    @JvmField var noMessages = false
    @JvmField var threshold = 7L
    @JvmField val pages = setOf("page")
}
