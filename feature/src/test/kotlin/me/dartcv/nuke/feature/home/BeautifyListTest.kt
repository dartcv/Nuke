package me.dartcv.nuke.feature.home

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.home.FakeConversations.Conversation
import org.junit.Assert.assertEquals
import org.junit.Test

class BeautifyListTest {
    private val scope = FakeScope()

    private fun color(flag: Long = 0, unread: Int = 0) = with(BeautifyList) { scope.colorOf(ListedConversation("a") { Conversation(flag, unread) }) }

    @Test fun theCardTellsWhatIsNew() {
        val pinned = 1L shl 62
        assertEquals(BeautifyList.OTHER, color())
        assertEquals(BeautifyList.PINNED, color(pinned))
        assertEquals(BeautifyList.UNREAD, color(pinned, unread = 2))
        scope.values[BeautifyList.unread] = false
        assertEquals(BeautifyList.PINNED, color(pinned, unread = 2))
    }
}
