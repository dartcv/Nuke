package me.dartcv.nuke.assembly

import me.dartcv.nuke.query.ScanState
import org.junit.Assert.assertEquals
import org.junit.Test

class StartupScanTest {
    private val log = mutableListOf<String>()
    private val result = ScanState.Finished(2, 1)

    private fun scan(pending: Boolean = true, safeMode: Boolean = false, identified: Boolean = true) =
        StartupScan(pending, safeMode, identified, { log += "start" }, { log += "announce ${it.ok}" }, { log += "boot" })

    @Test fun theBootMarkerWaitsForTheScan() {
        val s = scan()
        s.begin()
        s.bootReady()
        assertEquals("a native crash of the scan must count as a crashed start", listOf("start"), log)
        s.ended(result)
        assertEquals(listOf("start", "announce 2", "boot"), log)
    }

    @Test fun theBootMarkerWaitsForItsOwnTimeToo() {
        val s = scan()
        s.begin()
        s.ended(result)
        s.bootReady()
        assertEquals(listOf("start", "announce 2", "boot"), log)
    }

    @Test fun safeModeDoesNotScan() {
        val s = scan(safeMode = true)
        s.begin()
        s.bootReady()
        assertEquals(listOf("boot"), log)
    }

    @Test fun nothingPendingDoesNothing() {
        scan(pending = false).begin()
        assertEquals(emptyList<String>(), log)
    }

    @Test fun beginOnlyStartsOnce() {
        val s = scan()
        s.begin()
        s.begin()
        assertEquals(listOf("start"), log)
    }

    @Test fun theBootMarkerWaitsWhileTheWelcomeHoldsTheScan() {
        val s = scan()
        s.bootReady()
        assertEquals(emptyList<String>(), log)
        s.begin()
        s.ended(result)
        assertEquals(listOf("start", "announce 2", "boot"), log)
    }

    @Test fun manualScansAreNotAnnounced() {
        val s = scan()
        s.ended(result)
        s.begin()
        s.ended(null)
        s.ended(result)
        assertEquals("neither before nor after a failed startup scan", listOf("start"), log)
    }

    @Test fun unidentifiedCodeIsNotAnnounced() {
        val s = scan(identified = false)
        s.begin()
        s.ended(result)
        assertEquals(listOf("start"), log)
    }
}
