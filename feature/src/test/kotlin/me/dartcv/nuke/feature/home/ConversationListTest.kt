package me.dartcv.nuke.feature.home

import android.view.View
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.home.FakeConversations.Adapter
import me.dartcv.nuke.feature.home.FakeConversations.Counter
import me.dartcv.nuke.feature.home.FakeConversations.Entry
import me.dartcv.nuke.feature.home.FakeConversations.Holder
import me.dartcv.nuke.feature.home.FakeConversations.Page
import me.dartcv.nuke.feature.home.FakeConversations.RecyclerView
import me.dartcv.nuke.feature.home.FakeConversations.Request
import me.dartcv.nuke.feature.home.FakeConversations.Row
import me.dartcv.nuke.feature.home.FakeConversations.Source
import me.dartcv.nuke.feature.home.FakeConversations.load
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ConversationListTest {
    private val scope = FakeScope(FakeConversations.queries)

    @Test fun leavesOutWhatIsHidden() {
        val hidden = hashSetOf("b")
        scope.hideConversations(hidden::contains)
        assertEquals(listOf("a", "c"), scope.load("a", "b", "c", hasMore = true, next = 5))
        assertEquals(false, scope.call(FakeConversations.belongs, Entry("b")) { true })
        assertEquals(true, scope.call(FakeConversations.belongs, Entry("a")) { true })
        assertEquals("what WeChat leaves out stays out", false, scope.call(FakeConversations.belongs, Entry("a")) { false })
        hidden.clear()
        assertEquals(listOf("a", "b"), scope.load("a", "b"))
    }

    @Test fun whatIsHiddenDoesNotCount() {
        scope.hideConversations { it == "b" }
        val counter = Counter("a" to 2, "b" to 5)
        assertEquals(2, scope.call(FakeConversations.total, receiver = counter) { counter.total() })
        assertEquals(0, scope.call(FakeConversations.total, receiver = Counter()) { 0 })
    }

    @Test fun goesOnBehindAPageWithNothingLeft() {
        val starts = ArrayList<Long>()
        val source = object : Source() {
            override fun load(request: Request): Page {
                starts += request.start
                return FakeConversations.page(request, listOf("c"))
            }
        }
        scope.hideConversations { it != "c" }
        assertEquals(listOf("c"), scope.load("a", "b", hasMore = true, next = 5, source = source))
        assertEquals(listOf(5L), starts)
        assertEquals("the last page", emptyList<String>(), scope.load("a", source = source))
        assertEquals(listOf(5L), starts)
    }

    @Test fun findsTheListAndItsAdapter() {
        val adapter = Adapter()
        val list = RecyclerView(adapter)
        assertSame(list, scope.conversationListIn(Row(View(null), Row(list))))
        assertSame(adapter, adapterOf(list))
        assertNull(scope.conversationListIn(Row(View(null))))
    }

    @Test fun tellsTheRowOfAConversation() {
        val rows = ArrayList<ConversationRow>()
        scope.watchConversations { rows += it }
        val holder = Holder()
        val row = Row(holder = holder)
        holder.content = row
        scope.call(FakeConversations.bind, 3, holder, Entry("a"), null)
        assertEquals("a", rows.single().id)
        assertSame(row, rows.single().view)
    }
}
