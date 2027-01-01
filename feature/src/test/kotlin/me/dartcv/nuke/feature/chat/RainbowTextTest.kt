package me.dartcv.nuke.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class RainbowTextTest {
    @Test fun oneDrawingAsksForOneMore() {
        val frames = Frames(length = 50)
        assertEquals(listOf(true, false, false, true, false), listOf(0L, 1L, 49L, 50L, 99L).map(frames::isNext))
    }
}
