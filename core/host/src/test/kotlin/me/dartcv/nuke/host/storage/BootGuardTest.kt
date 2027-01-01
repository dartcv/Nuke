package me.dartcv.nuke.host.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BootGuardTest {
    @get:Rule val tmp = TemporaryFolder()
    private val guard by lazy { BootGuard(AtomicFile(File(tmp.root, "boot.json")), clock = { 5L }) }

    @Test fun finishedStartsNeverEnterSafeMode() {
        repeat(5) {
            assertFalse(guard.begin().safeMode)
            guard.finish()
        }
        assertEquals(0, guard.peek().unfinished)
    }

    @Test fun threeCrashedStartsEnterSafeModeOnce() {
        repeat(3) { assertFalse(guard.begin().safeMode) }
        val d = guard.begin()
        assertTrue(d.safeMode)
        assertTrue(d.enteredNow)
        assertEquals(3, d.crashedStarts)
        guard.finish()
        val next = guard.begin()
        assertTrue(next.safeMode)
        assertFalse(next.enteredNow)
    }

    @Test fun manualExitResetsTheCount() {
        repeat(4) { guard.begin() }
        guard.setSafeMode(false)
        assertFalse(guard.begin().safeMode)
        assertEquals(1, guard.peek().unfinished)
    }

    @Test fun peekDoesNotCount() {
        guard.begin()
        repeat(10) { guard.peek() }
        assertEquals(1, guard.peek().unfinished)
    }

    @Test fun corruptMarkerCountsAsFresh() {
        File(tmp.root, "boot.json").writeText("garbage")
        assertEquals(0, guard.begin().crashedStarts)
    }

    @Test fun beginRecordsTheStartTime() {
        guard.begin()
        assertEquals(5L, guard.peek().lastStart)
    }
}
