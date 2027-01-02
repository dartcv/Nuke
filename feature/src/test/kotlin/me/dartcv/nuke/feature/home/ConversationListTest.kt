package me.dartcv.nuke.feature.home

import android.view.View
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.home.FakeConversations.Adapter
import me.dartcv.nuke.feature.home.FakeConversations.ClassicView
import me.dartcv.nuke.feature.home.FakeConversations.Conversation
import me.dartcv.nuke.feature.home.FakeConversations.Counter
import me.dartcv.nuke.feature.home.FakeConversations.Entry
import me.dartcv.nuke.feature.home.FakeConversations.Page
import me.dartcv.nuke.feature.home.FakeConversations.RecyclerView
import me.dartcv.nuke.feature.home.FakeConversations.Request
import me.dartcv.nuke.feature.home.FakeConversations.Row
import me.dartcv.nuke.feature.home.FakeConversations.Source
import me.dartcv.nuke.feature.home.FakeConversations.bindRow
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
                return FakeConversations.page(request, listOf(Entry("c")))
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
        val row = scope.bindRow(Entry("a"))
        assertEquals("a", rows.single().id)
        assertSame(row, rows.single().view)
    }

    @Test fun aHeaderComesOnceAndGoes() {
        val classic = ClassicView()
        val adapter = Adapter()
        for ((list, headers) in listOf(classic to classic.headers, RecyclerView(adapter) to adapter.headers)) {
            headers += View(null)
            val header = ListHeader(scope, rank = 0, { list }) { View(null) }
            // As the first rows appear.
            header.attach()
            header.attach()
            assertEquals("the list cannot take it while it lays itself out", 1, headers.size)
            scope.runPosted()
            header.attach()
            scope.runPosted()
            assertEquals(2, headers.size)
            assertSame("behind WeChat's own", header.view, (headers[1] as HeaderBox).parts.single())
            header.detach()
            assertEquals(1, headers.size)
            assertNull(header.view)
        }
    }

    @Test fun aNewListGetsAHeaderToo() {
        val old = ClassicView()
        val new = ClassicView()
        var list = old
        val header = ListHeader(scope, rank = 0, { list }) { View(null) }
        header.attach()
        scope.runPosted()
        old.isInWindow = false
        list = new
        header.attach()
        scope.runPosted()
        assertSame(header.view, (new.headers.single() as HeaderBox).parts.single())
    }

    @Test fun theHeadersOfSeveralFeaturesShareOne() {
        val list = ClassicView()
        val (tabs, search) = listOf(1, 0).map { rank -> ListHeader(scope, rank, { list }) { View(null) } }
        for (header in listOf(tabs, search)) header.attach()
        scope.runPosted()
        val box = list.headers.single() as HeaderBox
        assertEquals("the one that came last is above", listOf(search.view, tabs.view), box.parts)
        val left = search.view
        tabs.detach()
        assertEquals(listOf(left), box.parts)
        assertSame(box, list.headers.single())
        search.detach()
        assertEquals("none is left empty", 0, list.headers.size)
        tabs.attach()
        scope.runPosted()
        assertSame("a new one", tabs.view, (list.headers.single() as HeaderBox).parts.single())
    }

    /** WeChat gives the list its own headers first, and the adapter last. It takes its first header for the one to scroll away. */
    @Test fun aHeaderWaitsForThoseOfWeChat() {
        val list = ClassicView(rows = null)
        val header = ListHeader(scope, rank = 0, { list }) { View(null) }
        header.attach()
        scope.runPosted()
        assertEquals(0, list.headers.size)
    }

    @Test fun tellsWhatIsUnreadOrPinned() {
        fun stateOf(conversation: Conversation) = ListedConversation("a") { conversation }.run { isUnread to isPinned }
        assertEquals(false to false, stateOf(Conversation(field_flag = 5)))
        assertEquals(true to false, stateOf(Conversation(field_unReadCount = 2)))
        assertEquals("marked by the user", true to false, stateOf(Conversation(field_attrflag = 1 shl 20)))
        assertEquals(false to true, stateOf(Conversation(field_flag = (1L shl 62) + 5)))
    }
}
