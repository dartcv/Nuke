package me.dartcv.nuke.feature.home

import me.dartcv.nuke.feature.FakeScope
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationMenuTest {
    private val menu = ConversationMenuStandIn()
    private val scope = FakeScope(menu.results)
    private val tapped = ArrayList<String>()

    @Test fun anItemStandsWithTheConversationsItIsFor() {
        scope.addToConversationMenu(ID, { id -> "title of $id".takeIf { id != "b" } }) { tapped += it }
        assertEquals(mapOf(4 to "delete", ID to "title of a"), menu.open(scope, "a"))
        assertEquals(true, menu.tap(scope, 4))
        assertEquals(false, menu.tap(scope, ID))
        assertEquals(listOf("a"), tapped)
        assertEquals(setOf(4), menu.open(scope, "b").keys)
    }

    @Test fun addsNothingWhereWeChatOpensNoMenu() {
        scope.addToConversationMenu(ID, { "title" }) { }
        assertEquals(emptyMap<Int, String>(), menu.open(scope, "a", own = emptyMap()))
    }

    private companion object {
        const val ID = 0x79010001
    }
}
