package me.dartcv.nuke.feature.home

import android.content.ContentValues
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.home.FakeConversations.Conversation
import org.junit.Assert.assertEquals
import org.junit.Test

class BeautifyListTest {
    private val scope = FakeScope()

    private fun color(vararg values: Pair<String, Any>) = with(BeautifyList) { scope.colorOf(ListedConversation("a") { Conversation(ContentValues(*values)) }) }

    @Test fun theCardTellsWhatIsNew() {
        val pinned = "flag" to (1L shl 62)
        assertEquals(BeautifyList.OTHER, color())
        assertEquals(BeautifyList.PINNED, color(pinned))
        assertEquals(BeautifyList.UNREAD, color(pinned, "unReadCount" to 2))
        assertEquals("marked by the user", BeautifyList.UNREAD, color("attrflag" to (1 shl 20)))
        scope.values[BeautifyList.unread] = false
        assertEquals(BeautifyList.PINNED, color(pinned, "unReadCount" to 2))
    }
}
