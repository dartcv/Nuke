package me.dartcv.nuke.feature.moments

import android.view.Menu
import android.view.MenuItem
import android.view.View
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.host.service.StoredPost
import me.dartcv.nuke.query.defs.MomentsQueries
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

class PostMenuTest {
    private val menu = PostMenuStandIn()
    private val scope = FakeScope(menu.results)
    private val tapped = ArrayList<Long>()

    private fun install(title: Int, fits: (StoredPost) -> Boolean = { true }) = scope.install(object : FeatureEntry {
        override fun FeatureScope.install() = addToPostMenu(title, "none", fits) { post -> tapped += post.id }
    })

    @Test
    fun anItemTellsWhichPostWasPressed() {
        install(1001)
        for ((id, pictures) in listOf(5L to false, 6L to true)) {
            assertEquals(listOf(1001), menu.open(scope, HostPost(id), pictures))
            menu.tap(scope, 1001, pictures)
        }
        assertEquals(listOf(5L, 6L), tapped)
    }

    @Test
    fun eachFeatureGetsItsOwnTaps() {
        install(1001)
        install(1002) { it.id == 5L }
        assertEquals(setOf(1001, 1002), menu.open(scope, HostPost(5)).toSet())
        assertEquals(listOf(1001), menu.open(scope, HostPost(6)))
        menu.tap(scope, 1001)
        assertEquals(listOf(6L), tapped)
    }

    @Test
    fun onlyATapOnTheOwnItemStopsWeChat() {
        install(1001)
        menu.open(scope, HostPost(5))
        assertEquals(1, menu.tapOther(scope))
        menu.tap(scope, 1001)
        assertEquals(listOf(5L), tapped)
    }
}

/** WeChat's part of the menu of a post. */
internal class PostMenuStandIn {
    open class Touch(private val post: HostPost) {
        fun info() = HostRow(post)
    }

    class PicturesTouch(post: HostPost) : Touch(post)

    @Suppress("UNUSED_PARAMETER", "unused")
    private class Listener(private val touch: Touch) {
        fun create(menu: Menu, view: View, info: Any?) = Unit
        fun select(item: MenuItem, index: Int) = Unit
    }

    @Suppress("UNUSED_PARAMETER", "unused")
    private class PicturesListener(private val touch: PicturesTouch) {
        fun create(menu: Menu, view: View, info: Any?) = Unit
        fun select(item: MenuItem, index: Int) = Unit
    }

    private fun named(owner: Class<*>, name: String) = owner.declaredMethods.single { it.name == name }

    private val create = named(Listener::class.java, "create")
    private val select = named(Listener::class.java, "select")
    private val createForPictures = named(PicturesListener::class.java, "create")
    private val selectForPictures = named(PicturesListener::class.java, "select")
    val results = mapOf(
        MomentsQueries.OfRow to named(HostRow::class.java, "toStored"),
        MomentsQueries.PostOfTouch to named(Touch::class.java, "info"),
        MomentsQueries.Menu to create,
        MomentsQueries.PicturesMenu to createForPictures,
        MomentsQueries.MenuTaps to listOf(select),
        MomentsQueries.PicturesMenuTap to selectForPictures,
    )

    private val items = ArrayList<Pair<Int, MenuItem>>()
    private val menu = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Menu::class.java)) { _, method, args ->
        check(method.name == "add")
        item().also { items += args[1] as Int to it }
    } as Menu

    private fun item(): MenuItem {
        lateinit var self: Any
        self = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(MenuItem::class.java)) { _, method, args ->
            when (method.name) {
                "equals" -> args[0] === self
                "hashCode" -> System.identityHashCode(self)
                else -> throw UnsupportedOperationException(method.name)
            }
        }
        return self as MenuItem
    }

    /** The user presses [post]; gives the ids of what the features added. */
    fun open(scope: FakeScope, post: HostPost, pictures: Boolean = false): List<Int> {
        items.clear()
        val receiver = if (pictures) PicturesListener(PicturesTouch(post)) else Listener(Touch(post))
        scope.call(if (pictures) createForPictures else create, menu, View(null), null, receiver = receiver)
        return items.map { it.first }
    }

    fun tap(scope: FakeScope, id: Int, pictures: Boolean = false) {
        scope.call(if (pictures) selectForPictures else select, items.single { it.first == id }.second, 0) { error("WeChat got the tap") }
        scope.runPosted()
    }

    /** How often WeChat learns of a tap on an item of its own. */
    fun tapOther(scope: FakeScope): Int {
        var calls = 0
        scope.call(select, item(), 0) { calls++ }
        scope.runPosted()
        return calls
    }
}
