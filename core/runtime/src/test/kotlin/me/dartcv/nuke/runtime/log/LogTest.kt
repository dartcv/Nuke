package me.dartcv.nuke.runtime.log

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class LogTest {
    @After fun reset() {
        Log.sink = LogSink { _, _, _ -> }
    }

    @Test fun sinkReceivesLevelMessageAndError() {
        val seen = mutableListOf<Triple<LogLevel, String, Throwable?>>()
        Log.sink = LogSink { l, m, e -> seen += Triple(l, m, e) }
        val boom = IllegalStateException()
        Log.i("hello")
        Log.e("bad", boom)
        assertEquals(listOf(Triple(LogLevel.INFO, "hello", null), Triple(LogLevel.ERROR, "bad", boom)), seen)
    }

    @Test fun failingSinkIsSwallowed() {
        Log.sink = LogSink { _, _, _ -> error("sink") }
        Log.w("x")
    }
}
