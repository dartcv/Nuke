package me.dartcv.nuke.feature.message

import android.view.Menu
import android.view.MenuItem
import android.view.View
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.MessageMenuQueries
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/** A message with the fields of WeChat's class. */
@Suppress("PropertyName", "unused") // WeChat's names, read by reflection.
class TableMessage(
    val field_type: Int = 1,
    val field_content: String = "",
    val field_talker: String = "wxid_a",
    val field_isSend: Int = 0,
    val field_msgId: Long = 1,
    val field_msgSvrId: Long = 100,
    val field_createTime: Long = 0,
    val field_status: Int = 3,
    val field_imgPath: String? = null,
)

/** WeChat's part of the menu of a message. */
class MessageMenuStandIn {
    class Tag(private val message: TableMessage) {
        fun message() = message
    }

    private class Pressed(private val message: TableMessage) : View(null) {
        private val tags = HashMap<Int, Any?>()
        override fun getTag(): Any = Tag(message)
        override fun setTag(key: Int, tag: Any?) = tags.set(key, tag)
    }

    @Suppress("UNUSED_PARAMETER")
    class Listener {
        fun create(menu: Menu, view: View, info: Any?) = Unit
        val selected = ArrayList<Int>()
        fun select(item: MenuItem, index: Int) = Unit.also { selected += item.itemId }
    }

    private class Entry(val id: Int, val title: String)

    private val create = method(Listener::class.java, "create")
    private val select = method(Listener::class.java, "select")

    /** What WeChat's own code for a tap gets; in a test that is only what something else calls it with. */
    val listener = Listener()
    val results = mapOf(
        MessageMenuQueries.Create to create,
        MessageMenuQueries.Select to select,
        MessageMenuQueries.TagMessage to method(Tag::class.java, "message"),
    )

    /** What WeChat puts into the menu itself, by id. */
    var own = listOf(100, 102)
    private val items = ArrayList<MenuItem>()
    private var pressed: View? = null

    val ids: List<Int> get() = items.map { it.itemId }

    /** The user presses [message]; gives the ids of the items. */
    fun open(scope: FakeScope, message: TableMessage): List<Int> {
        items.clear()
        scope.call(create, menu, Pressed(message).also { pressed = it }, null) { own.forEach { items += item(it, "own") } }
        return ids
    }

    fun tap(scope: FakeScope, id: Int) {
        scope.call(select, items.single { it.itemId == id }, ids.indexOf(id), receiver = listener)
        scope.runPosted()
    }

    private val menu = proxy<Menu> { name, args ->
        when (name) {
            "size" -> items.size
            "getItem" -> items[args[0] as Int]
            "add" -> item(args[1] as Int, args[3] as String).also { items += it }
            "findItem" -> items.firstOrNull { it.itemId == args[0] }
            "removeItem" -> items.removeAll { it.itemId == args[0] }.let { }
            else -> throw UnsupportedOperationException(name)
        }
    }

    private fun item(id: Int, title: String): MenuItem = Entry(id, title).let { entry ->
        proxy { name, _ ->
            when (name) {
                "getItemId" -> entry.id
                "getTitle" -> entry.title
                "getGroupId" -> 7
                else -> throw UnsupportedOperationException(name)
            }
        }
    }

    private inline fun <reified T : Any> proxy(crossinline answer: (String, Array<Any?>) -> Any?): T {
        lateinit var self: Any
        self = Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            when (method.name) {
                "equals" -> args[0] === self
                "hashCode" -> System.identityHashCode(self)
                else -> answer(method.name, args ?: emptyArray())
            }
        }
        return self as T
    }

    private fun method(owner: Class<*>, name: String): Method = owner.declaredMethods.single { it.name == name }
}
