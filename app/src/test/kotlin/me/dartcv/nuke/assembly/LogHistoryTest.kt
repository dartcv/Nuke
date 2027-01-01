package me.dartcv.nuke.assembly

import me.dartcv.nuke.runtime.log.LogLevel
import me.dartcv.nuke.runtime.log.LogSink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LogHistoryTest {
    private val passed = mutableListOf<String>()
    private val history = LogHistory({ _, message, _ -> passed += message }, capacity = 3) { 0 }

    private fun messages() = history.text().lines().map { it.substringAfter(" I ") }

    @Test fun keepsTheLatestLinesAndPassesAllOn() {
        for (i in 1..5) history.write(LogLevel.INFO, "line $i", null)
        assertEquals(listOf("line 3", "line 4", "line 5"), messages())
        assertEquals(5, passed.size)
    }

    @Test fun debugLinesOnlyPass() {
        history.write(LogLevel.DEBUG, "noise", null)
        assertEquals("", history.text())
        assertEquals(listOf("noise"), passed)
    }

    @Test fun exceptionsLoseTheirMessages() {
        history.write(LogLevel.ERROR, "failed", RuntimeException("dear\nat home", IllegalStateException("friend")))
        val text = history.text()
        assertFalse(text, text.contains("dear") || text.contains("home") || text.contains("friend"))
        assertTrue(text, text.contains(" E failed\njava.lang.RuntimeException\n\tat ") && text.contains("Caused by: java.lang.IllegalStateException"))
    }

    @Test fun aCauseThatPointsBackEnds() {
        val outer = RuntimeException()
        outer.initCause(IllegalStateException(outer))
        history.write(LogLevel.WARN, "loop", outer)
        assertTrue(history.text().contains("IllegalStateException"))
    }

    @Test fun numbersAndPathsAreMasked() {
        history.write(LogLevel.INFO, "user=123456789 file=/data/app/x/base.apk", null)
        assertEquals(listOf("user=12*****89 file=<path>"), messages())
    }

    @Test fun aBrokenSinkDoesNotCostTheLine() {
        val broken = LogHistory(LogSink { _, _, _ -> error("sink") }) { 0 }
        assertThrows(IllegalStateException::class.java) { broken.write(LogLevel.INFO, "kept", null) }
        assertTrue(broken.text().endsWith(" I kept"))
    }
}
