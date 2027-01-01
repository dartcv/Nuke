package me.dartcv.nuke.feature.chat

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.defs.ChatScreenQueries

/** Stand-ins for WeChat's chat: the classes that its rows and its list are made of, with the members that the module uses. */
internal object FakeChat {
    class Context(private val peer: String) {
        fun talker(): String = peer
    }

    class Params(@JvmField val context: Context, @JvmField val message: TableMessage)

    open class Item(@JvmField val params: Params)
    class GroupedItem(params: Params) : Item(params)

    open class Views(
        @JvmField val avatarIV: View? = null,
        @JvmField val timeTV: TextView? = null,
        @JvmField val userTV: TextView? = null,
        @JvmField val avatarMask: View? = null,
        private val main: View? = null,
    ) {
        fun getMainContainerView(): View? = main
    }

    class Holder(@JvmField val itemView: View)

    class Adapter(@JvmField val context: Context) {
        var refills = 0
        fun notifyDataSetChanged() = Unit.also { refills++ }
    }

    class ListView(private val adapter: Adapter?, var shown: Boolean = true) : View(null) {
        fun getBaseAdapter(): Adapter? = adapter
        override fun isShown() = shown
    }

    /** A view with [children] that remembers the holder of its views. */
    class Group(private vararg val children: View, private val views: Any? = null) : ViewGroup(null) {
        override fun getChildCount() = children.size
        override fun getChildAt(index: Int) = children[index]
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = Unit
        override fun getTag() = views
    }

    class Messages(private vararg val all: TableMessage?) {
        fun getCount() = all.size
        fun getItem(index: Int): TableMessage? = all.getOrNull(index)
    }

    class Binder(@JvmField val messages: Messages) {
        @Suppress("UNUSED_PARAMETER")
        fun bind(holder: Holder, item: Item, position: Int) = Unit
    }

    private val bind = Binder::class.java.getDeclaredMethod("bind", Holder::class.java, Item::class.java, Int::class.javaPrimitiveType)

    /** What the queries for the rows and the open chat find. */
    val queries: Map<Query, Any> = mapOf(
        ChatScreenQueries.BindRow to bind,
        ChatScreenQueries.RowMessage to Params::class.java.getDeclaredField("message"),
        ChatScreenQueries.RowAdapter to Binder::class.java.getDeclaredField("messages"),
        ChatScreenQueries.ListAdapter to ListView::class.java.getDeclaredMethod("getBaseAdapter"),
        ChatScreenQueries.Talker to Context::class.java.getDeclaredMethod("talker"),
    )

    /** WeChat puts [message], which comes after [above], into the row that has [views]. */
    fun FakeScope.show(message: TableMessage, views: Views, row: View = Group(views = views), above: TableMessage? = null) {
        call(bind, Holder(row), Item(Params(Context(message.field_talker), message)), 1, receiver = Binder(Messages(above, message)))
    }
}
