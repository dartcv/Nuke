package me.dartcv.nuke.feature.home

import android.view.View
import android.view.ViewGroup
import android.widget.ListAdapter
import android.widget.ListView
import android.widget.SimpleAdapter
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.defs.ConversationListQueries

/** Stand-ins for the list on WeChat's main screen, with the members that the module uses. */
internal object FakeConversations {

    @Suppress("unused", "PropertyName") // As in WeChat.
    class Conversation(@JvmField val field_flag: Long = 0, @JvmField val field_unReadCount: Int = 0, @JvmField val field_attrflag: Int = 0)

    class Entry(private val id: String, flag: Long = 0, unread: Int = 0) : Comparable<Any> {
        @Suppress("unused") // As in WeChat.
        @JvmField val conversation = Conversation(flag, unread)

        override fun compareTo(other: Any): Int = 0
        fun id() = id
    }

    class Request(@JvmField var start: Long) {
        @Suppress("unused") // As in WeChat, where it must not be taken for the place to start at.
        @JvmField val asked: Long = 7
    }

    class Page(@JvmField val request: Request) {
        @JvmField var entries: ArrayList<Entry>? = null
        @JvmField var hasMore = false
        @JvmField var next = 0L
    }

    @Suppress("UNUSED_PARAMETER")
    open class Source {
        open fun load(request: Request): Page = Page(request)
        fun belongs(entry: Entry): Boolean = true
    }

    class Holder {
        @Suppress("unused") // WeChat's rows lack some views.
        @JvmField var badge: View? = null
        @JvmField var content: View? = null
    }

    /** A view with [children] that remembers the holder of its views. */
    class Row(private vararg val children: View, private val holder: Any? = null) : ViewGroup(null) {
        override fun getChildCount() = children.size
        override fun getChildAt(index: Int) = children[index]
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = Unit
        override fun getTag() = holder
    }

    class Adapter {
        var reloads = 0
        val headers = ArrayList<View>()
        fun reload() = Unit.also { reloads++ }

        @Suppress("UNUSED_PARAMETER")
        fun removeHeader(id: Long, isOneChange: Boolean) = Unit.also { headers.removeAll { it.hashCode().toLong() == id } }
    }

    class ClassicView(private val rows: ListAdapter? = SimpleAdapter(null, null, 0, null, null)) : ListView(null) {
        val headers = ArrayList<View>()
        var isInWindow = true
        private val tags = HashMap<Int, Any?>()
        override fun getTag(key: Int) = tags[key]
        override fun setTag(key: Int, tag: Any?) = Unit.also { tags[key] = tag }
        override fun isAttachedToWindow() = isInWindow
        override fun getAdapter() = rows
        override fun addHeaderView(view: View, data: Any?, isSelectable: Boolean) = Unit.also { headers += view }
        override fun removeHeaderView(view: View) = headers.remove(view)
    }

    class RecyclerView(private val adapter: Adapter) : View(null) {
        private val tags = HashMap<Int, Any?>()
        override fun getTag(key: Int) = tags[key]
        override fun setTag(key: Int, tag: Any?) = Unit.also { tags[key] = tag }
        override fun isAttachedToWindow() = true
        fun getAdapter() = adapter
        fun addHeaderView(view: View) = Unit.also { adapter.headers += view }
    }

    class Screen {
        companion object {
            @JvmStatic fun current(): Any? = null
        }
    }

    @Suppress("UNUSED_PARAMETER")
    class Binder {
        fun bind(position: Int, holder: Holder, entry: Entry, conversation: Conversation?) = Unit
    }

    class Numbers {
        @JvmField val unread: Map<String, Int> = HashMap()
        @JvmField val changed: Map<String, Long> = HashMap()
    }

    class Counter(vararg unread: Pair<String, Int>) {
        @Suppress("unused") // As in WeChat.
        @JvmField val waiting = ArrayList<String>()
        @JvmField val numbers = Numbers().apply {
            (this.unread as HashMap) += unread
            (changed as HashMap) += unread.map { it.first to 1L }
        }

        fun total(): Int = numbers.unread.values.sum()
    }

    class Folder {
        fun isEnough(count: Int) = count > 5
    }

    class Tabs {
        fun update() = Unit
    }

    val compare = method(Entry::class.java, "compareTo")
    val enough = method(Folder::class.java, "isEnough")
    val total = method(Counter::class.java, "total")
    val load = method(Source::class.java, "load")
    val belongs = method(Source::class.java, "belongs")
    val bind = method(Binder::class.java, "bind")

    val queries: Map<Query, Any> = mapOf(
        ConversationListQueries.MainScreen to method(Screen::class.java, "current"),
        ConversationListQueries.ClassicView to ClassicView::class.java,
        ConversationListQueries.RecyclerView to RecyclerView::class.java,
        ConversationListQueries.LoadPage to load,
        ConversationListQueries.Belongs to belongs,
        ConversationListQueries.EntryId to method(Entry::class.java, "id"),
        ConversationListQueries.BindRow to bind,
        ConversationListQueries.CompareEntries to compare,
        ConversationListQueries.EnoughToFold to listOf(enough),
        ConversationListQueries.TotalUnread to total,
        ConversationListQueries.UpdateUnread to method(Tabs::class.java, "update"),
        ConversationListQueries.Reload to listOf(method(Adapter::class.java, "reload")),
        ConversationListQueries.AddRecyclerHeader to method(RecyclerView::class.java, "addHeaderView"),
        ConversationListQueries.RemoveRecyclerHeader to method(Adapter::class.java, "removeHeader"),
    )

    /** What the list gets when WeChat loads a page with [ids]. */
    fun FakeScope.load(vararg ids: String, hasMore: Boolean = false, next: Long = 0, source: Source = Source()): List<String> =
        load(ids.map(::Entry), hasMore, next, source)

    fun FakeScope.load(entries: List<Entry>, hasMore: Boolean = false, next: Long = 0, source: Source = Source()): List<String> {
        val request = Request(Long.MAX_VALUE)
        val page = call(load, request, receiver = source) { page(request, entries, hasMore, next) } as Page
        return page.entries!!.map { it.id() }
    }

    fun page(request: Request, entries: List<Entry>, hasMore: Boolean = false, next: Long = 0) = Page(request).also {
        it.entries = ArrayList(entries)
        it.hasMore = hasMore
        it.next = next
    }

    /** WeChat puts [entry] into a row, which this returns. */
    fun FakeScope.bindRow(entry: Entry): View {
        val holder = Holder()
        return Row(holder = holder).also {
            holder.content = it
            call(bind, 3, holder, entry, null)
        }
    }

    private fun method(owner: Class<*>, name: String) = owner.declaredMethods.single { it.name == name }
}
