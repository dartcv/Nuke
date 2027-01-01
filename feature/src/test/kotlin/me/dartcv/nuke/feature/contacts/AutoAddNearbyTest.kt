package me.dartcv.nuke.feature.contacts

import android.app.Activity
import android.view.Menu
import android.view.MenuItem
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.defs.NearbyQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.util.LinkedList

class AutoAddNearbyTest {
    /** One person as WeChat holds them: field 1 is the user name, field 2 the nickname. */
    class Person(private val username: String, private val nickname: String) {
        @Suppress("unused") fun toByteArray(): ByteArray = field(1, username) + field(2, nickname)
        private fun field(number: Int, text: String) = text.toByteArray().let { byteArrayOf((number shl 3 or 2).toByte(), it.size.toByte()) + it }
    }

    /** WeChat declares a List and puts a LinkedList into it. */
    class Page : Activity() {
        @JvmField var people: List<Any>? = LinkedList()
        @Suppress("unused") fun onSceneEnd() = Unit
    }

    @Suppress("unused", "UNUSED_PARAMETER")
    private class Listener {
        fun onCreateMMMenu(menu: Menu) = Unit
        fun onMMMenuItemSelected(item: MenuItem, index: Int) = Unit
    }

    private val answered = Page::class.java.getDeclaredMethod("onSceneEnd")
    private val create = Listener::class.java.declaredMethods.single { it.name == "onCreateMMMenu" }
    private val select = Listener::class.java.declaredMethods.single { it.name == "onMMMenuItemSelected" }
    private val list: Map<Query, Any> =
        mapOf(NearbyQueries.OnSceneEnd to answered, NearbyQueries.People to Page::class.java.getDeclaredField("people"))
    private val menu: Map<Query, Any> =
        mapOf(NearbyQueries.Page to Page::class.java, NearbyQueries.CreateMenu to create, NearbyQueries.MenuClick to select)

    private val page = Page().apply { people = LinkedList(listOf(Person("wxid_a", "Ann"), Person("wxid_b", ""))) }
    private val own = R.string.feature_contacts_auto_add_nearby_menu

    private fun scope(results: Map<Query, Any>) = FakeScope(results).apply { showsDialogs = true }.install(AutoAddNearby)

    /** The ids of the items after WeChat has filled its menu; it gives all of its own the same one. */
    private fun FakeScope.openMenu(): List<Int> {
        val ids = ArrayList<Int>()
        val shown = proxy<Menu> { _, args -> item(args[1] as Int).also { ids += args[1] as Int } }
        call(create, shown, receiver = Listener()) { repeat(5) { ids += -1 } }
        return ids
    }

    /** Whether WeChat hears of it. */
    private fun FakeScope.tapItem(id: Int, index: Int): Boolean {
        var passed = false
        call(select, item(id), index, receiver = Listener()) { passed = true }
        runPosted()
        return passed
    }

    private fun item(id: Int): MenuItem = proxy { name, _ -> if (name == "getItemId") id else throw UnsupportedOperationException(name) }

    private inline fun <reified T> proxy(crossinline answer: (String, Array<out Any?>) -> Any?): T =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, args -> answer(method.name, args.orEmpty()) } as T

    @Test fun keepsWhoThePageHasLoaded() {
        val scope = scope(list)
        scope.call(answered, receiver = page)
        scope.call(answered, receiver = page)
        scope.tap(AutoAddNearby.show)
        assertEquals("Ann (wxid_a)\nwxid_b (wxid_b)", scope.dialogs.single().text)
    }

    @Test fun anEmptyPageKeepsNobody() {
        val scope = scope(list)
        scope.call(answered, receiver = Page().apply { people = null })
        scope.call(answered, receiver = Page())
        scope.tap(AutoAddNearby.show)
        assertEquals("#${R.string.feature_contacts_auto_add_nearby_empty}", scope.dialogs.single().text)
    }

    @Test fun theItemComesAfterThoseOfWeChat() {
        assertEquals(listOf(-1, -1, -1, -1, -1, own), scope(list + menu).openMenu())
    }

    @Test fun aTapShowsThePeopleOfTheOpenPage() {
        val scope = scope(list + menu).apply { front = page }
        assertEquals("WeChat does not know the item", false, scope.tapItem(own, 5))
        assertEquals("Ann (wxid_a)\nwxid_b (wxid_b)", scope.dialogs.single().text)
    }

    @Test fun otherItemsStayWithWeChat() {
        val scope = scope(list + menu).apply { front = page }
        assertTrue(scope.tapItem(-1, 0))
        assertTrue(scope.dialogs.isEmpty())
    }

    @Test fun addsNoItemThatCannotBeTapped() {
        assertEquals(List(5) { -1 }, scope(list + menu - NearbyQueries.MenuClick).openMenu())
    }
}
