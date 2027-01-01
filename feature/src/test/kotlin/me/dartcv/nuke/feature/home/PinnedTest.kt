package me.dartcv.nuke.feature.home

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.api.PeerNumbersOption
import me.dartcv.nuke.feature.home.FakeConversations.Entry
import org.junit.Assert.assertEquals
import org.junit.Test

class PinnedTest {
    private val scope = FakeScope(FakeConversations.queries)
    private val pinned = 1L shl 62

    private fun compare(one: Entry, other: Entry) = scope.call(FakeConversations.compare, other, receiver = one) { 7 }

    @Test fun theHigherNumberComesFirst() {
        scope.values[Pinned.order] = mapOf("a" to 3, "b" to 1)
        scope.install(Pinned)
        assertEquals(-1, compare(Entry("a", pinned + 1), Entry("b", pinned + 2)))
        assertEquals(1, compare(Entry("c", pinned + 1), Entry("b", pinned + 2)))
        assertEquals("the same number", 7, compare(Entry("c", pinned), Entry("d", pinned)))
        assertEquals("not pinned", 7, compare(Entry("a", 5), Entry("b", pinned)))
    }

    @Test fun oneNumberStandsForTheOthers() {
        scope.values[Pinned.order] = mapOf(PeerNumbersOption.EVERY to 2, "a" to 1)
        scope.install(Pinned)
        assertEquals(1, compare(Entry("a", pinned), Entry("b", pinned)))
    }

    @Test fun foldsOnlyIfAllowed() {
        scope.install(Pinned)
        assertEquals(true, scope.call(FakeConversations.enough, 9) { true })
        scope.change(Pinned.neverFold, true)
        assertEquals(false, scope.call(FakeConversations.enough, 9) { true })
    }
}
