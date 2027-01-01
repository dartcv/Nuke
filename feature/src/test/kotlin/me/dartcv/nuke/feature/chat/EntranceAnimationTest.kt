package me.dartcv.nuke.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntranceAnimationTest {
    private val entrances = Entrances()

    @Test fun onlyNewMessagesMoveAndOnlyOnce() {
        assertFalse(entrances.enters(4, newest = 5, history = false))
        assertFalse(entrances.enters(5, newest = 5, history = false))
        assertEquals(listOf(true, true, false), listOf(7L, 6L, 7L).map { entrances.enters(it, newest = 7, history = false) })
    }

    @Test fun whatCameWhileTheChatWasClosedIsNotNew() {
        entrances.enters(5, newest = 5, history = false)
        entrances.opened()
        assertFalse(entrances.enters(6, newest = 6, history = false))
    }

    @Test fun withTheHistoryEveryMessageMovesOnce() {
        assertTrue(entrances.enters(4, newest = 5, history = true))
        assertFalse(entrances.enters(4, newest = 5, history = true))
    }
}
