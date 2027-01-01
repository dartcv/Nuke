package me.dartcv.nuke.feature.home

import android.view.Menu
import android.view.MenuItem
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.defs.ConversationMenuQueries
import java.lang.reflect.Proxy

/** WeChat's part of the menu of a conversation. */
internal class ConversationMenuStandIn {
    @Suppress("UNUSED_PARAMETER", "unused")
    private class Listener(@JvmField var conversation: String?) {
        @JvmField val tag: String = "a text that cannot change"
        fun create(menu: Menu, view: Any?, info: Any?) = Unit
        fun select(item: MenuItem, index: Int) = Unit
    }

    private val create = Listener::class.java.declaredMethods.single { it.name == "create" }
    private val select = Listener::class.java.declaredMethods.single { it.name == "select" }
    val results: Map<Query, Any> = mapOf(ConversationMenuQueries.Create to create, ConversationMenuQueries.Select to select)

    private val items = LinkedHashMap<Int, String>()

    /** The user presses the row of [conversation]; gives the titles of the menu by the ids of the items. */
    fun open(scope: FakeScope, conversation: String, own: Map<Int, String> = mapOf(4 to "delete")): Map<Int, String> {
        items.clear()
        scope.call(create, menu, null, null, receiver = Listener(conversation)) { items += own }
        return LinkedHashMap(items)
    }

    /** Whether WeChat hears of it. */
    fun tap(scope: FakeScope, id: Int): Boolean {
        var passed = false
        scope.call(select, item(id), 0, receiver = Listener(null)) { passed = true }
        scope.runPosted()
        return passed
    }

    private val menu = proxy<Menu> { name, args ->
        when (name) {
            "size" -> items.size
            "getItem" -> item(items.keys.elementAt(args[0] as Int))
            "add" -> item(args[1] as Int).also { items[args[1] as Int] = args[3] as String }
            else -> throw UnsupportedOperationException(name)
        }
    }

    private fun item(id: Int): MenuItem = proxy { name, _ ->
        when (name) {
            "getItemId" -> id
            "getGroupId" -> 7
            else -> throw UnsupportedOperationException(name)
        }
    }

    private inline fun <reified T : Any> proxy(crossinline answer: (String, Array<Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args -> answer(method.name, args ?: emptyArray()) } as T
}
