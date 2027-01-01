package me.dartcv.nuke.host.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class BootCompletionTest {
    private val scheduled = mutableListOf<Pair<Long, () -> Unit>>()
    private var resumed = false
    private var finished = 0
    private val completion = BootCompletion({ delay, action -> scheduled += delay to action }, { resumed }, { finished++ })

    @Test fun earlyClearsWhenNoActivityResumed() {
        completion.onEarly()
        assertEquals(BootGuard.CLEAR_DELAY_MS, scheduled.single().first)
        scheduled.single().second()
        assertEquals(1, finished)
    }

    @Test fun earlyLeavesTheMarkerToTheFirstFrameOnceAnActivityResumed() {
        completion.onEarly()
        resumed = true
        scheduled.single().second()
        assertEquals(0, finished)
    }

    @Test fun deferredClears() {
        completion.onDeferred()
        assertEquals(BootGuard.CLEAR_DELAY_MS, scheduled.single().first)
        scheduled.single().second()
        assertEquals(1, finished)
    }
}
