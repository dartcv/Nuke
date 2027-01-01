package me.dartcv.nuke.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class CleanNicknamesTest {
    private fun clean(name: String) = CleanNicknames.disturbing(name).asReversed().fold(name) { rest, range -> rest.removeRange(range) }

    private fun cut(name: String, longest: Int) = name.take(CleanNicknames.endOf(name, longest))

    @Test fun removesWhatDisturbsTheLine() {
        assertEquals("Ann", clean("A\u202En\u200Bn\n"))
        assertEquals("ab", clean("a\u200Db"))
        assertEquals("e\u0301\u0302x", clean("e\u0301\u0302\u0303\u0304x"))
    }

    @Test fun keepsOrdinaryNames() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69"
        for (name in listOf("王小明 (北京)", "José", "$family❤\uFE0F\u200D\uD83D\uDD25")) assertEquals(name, clean(name))
    }

    @Test fun cutsBetweenCharacters() {
        assertEquals("abc", cut("abc", 0))
        assertEquals("abc", cut("abc", 3))
        assertEquals("a\uD83D\uDC68", cut("a\uD83D\uDC68b", 2))
    }
}
