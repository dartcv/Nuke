package me.dartcv.nuke.feature.home

import android.content.Context
import android.util.SparseArray
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.defs.PlusMenuQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class PlusMenuTest {
    class Content(@JvmField val id: Int, @JvmField val title: String, text: String, @JvmField val icon: Int, color: Int) {
        val rest = "$text$color"
    }

    class Item(@JvmField val content: Content)

    /** Android's class does nothing here. */
    class Items(vararg items: Any?) : SparseArray<Any?>() {
        private val all = items.toMutableList()
        override fun size() = all.size
        override fun get(key: Int) = all[key]
        override fun put(key: Int, value: Any?) = all.add(key, value)
        override fun clone() = Items(*all.toTypedArray())
    }

    class Adapter : BaseAdapter() {
        var changes = 0
        override fun getCount() = 0
        override fun getItem(position: Int) = null
        override fun getItemId(position: Int) = 0L
        override fun getView(position: Int, view: View?, parent: ViewGroup?): View? = null
        override fun notifyDataSetChanged() = Unit.also { changes++ }
    }

    @Suppress("UNUSED_PARAMETER")
    open class Base {
        var closed = 0
        fun show(gravity: Int) = true
        fun hide() = Unit.also { closed++ }
    }

    @Suppress("UNUSED_PARAMETER")
    class PlusMenu(@JvmField var items: SparseArray<*>?) : Base() {
        @JvmField val adapter: Adapter? = Adapter()
        @JvmField val context: Context = object : android.content.ContextWrapper(null) {
            override fun getResources() = null
        }

        fun onItemClick(list: View?, view: View?, position: Int, id: Long) = Unit

        companion object {
            @JvmStatic fun own(id: Int): Content? = null
        }
    }

    internal companion object {
        private fun method(owner: Class<*>, name: String) = owner.declaredMethods.single { it.name == name }
        val show = method(Base::class.java, "show")
        val tap = method(PlusMenu::class.java, "onItemClick")
        val queries = mapOf<Query, Any>(
            PlusMenuQueries.Show to show,
            PlusMenuQueries.Hide to method(Base::class.java, "hide"),
            PlusMenuQueries.Tap to tap,
            PlusMenuQueries.OwnEntry to method(PlusMenu::class.java, "own"),
            PlusMenuQueries.NewItem to Item::class.java.constructors.single(),
        )
    }

    private val scope = FakeScope(queries)
    private val kept = Items("scan", "pay")
    private val menu = PlusMenu(kept)
    private val taps = ArrayList<String>()

    private fun titles() = (2 until menu.items!!.size()).map { (menu.items!!.get(it) as Item).content.title }

    @Test fun entriesStandBehindThoseOfWeChat() {
        var title: String? = "one"
        scope.addToPlusMenu(1, "setting", { title }) { taps += "one" }
        scope.addToPlusMenu(2, "setting", { "two" }) { taps += "two" }
        scope.call(show, 0, receiver = menu)
        assertEquals(setOf("one", "two"), titles().toSet())
        assertEquals("what WeChat keeps", 2, kept.size())
        assertEquals(2, menu.adapter!!.changes)

        title = "other"
        menu.items = kept
        scope.call(show, 0, receiver = menu)
        assertEquals(setOf("other", "two"), titles().toSet())

        title = null
        menu.items = kept
        scope.call(show, 0, receiver = menu)
        assertEquals(listOf("two"), titles())
    }

    @Test fun aTapClosesTheMenuFirst() {
        scope.addToPlusMenu(1, "setting", { "one" }) { taps += "one after ${menu.closed}" }
        scope.call(show, 0, receiver = menu)
        var passed = 0
        scope.call(tap, null, null, 1, 0L, receiver = menu) { passed++ }
        assertEquals(1, passed)
        scope.call(tap, null, null, 2, 0L, receiver = menu) { passed++ }
        assertEquals("WeChat does not hear of it", 1, passed)
        scope.runPosted()
        assertEquals(listOf("one after 1"), taps)
    }

    @Test fun leavesOtherMenusAlone() {
        scope.addToPlusMenu(1, "setting", { "one" }) { }
        scope.call(show, 0, receiver = Base())
        scope.call(tap, null, null, 0, 0L, receiver = menu)
        assertEquals(0, menu.closed)
    }
}
