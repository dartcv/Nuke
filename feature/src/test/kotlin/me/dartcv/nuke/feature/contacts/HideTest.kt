package me.dartcv.nuke.feature.contacts

import android.app.Activity
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.home.FakeConversations
import me.dartcv.nuke.feature.home.FakeConversations.load
import me.dartcv.nuke.query.defs.ContactListQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HideTest {
    open class Columns(@Suppress("unused") @JvmField val field_username: String)
    class Contact(id: String) : Columns(id)
    class Entry(@Suppress("unused") private val contact: Contact, val id: String)
    class FoundEntry(@Suppress("unused") private val text: String, val id: String?)
    class FoundPart(@Suppress("unused") var entries: List<Any>)

    @Suppress("UNUSED_PARAMETER", "unused")
    class WeChat {
        fun addresses(entries: List<Any>): List<Any> = entries
        fun found(part: FoundPart) = Unit
        fun notify(owner: Any?, id: String) = Unit
        companion object {
            val refreshed = ArrayList<Any?>()
            @JvmStatic fun refresh(list: Any, config: Any?, mask: Int, marker: Any?) = Unit.also { refreshed.add(listOf(list, config, mask, marker)) }
        }
    }

    private fun method(name: String) = WeChat::class.java.declaredMethods.single { it.name == name }
    private val scope = FakeScope(
        FakeConversations.queries + mapOf(
            ContactListQueries.Addresses to method("addresses"), ContactListQueries.RefreshAddresses to method("refresh"),
            ContactListQueries.Found to method("found"), ContactListQueries.Notify to method("notify"),
        ),
    )
    private val list = WeChat()

    @Before fun install() {
        WeChat.refreshed.clear()
        scope.values[Hide.peers] = listOf("b", "2@chatroom")
        scope.install(Hide)
    }

    private fun addresses(vararg ids: String): List<String> {
        val entries = ids.map { Entry(Contact(it), it) }
        var shown: List<*> = emptyList<Any>()
        scope.call(method("addresses"), entries, receiver = list) { shown = it[0] as List<*>; shown }
        assertEquals("WeChat's own list stays", ids.size, entries.size)
        return shown.map { (it as Entry).id }
    }

    private fun announces(id: String): Boolean {
        var isPassed = false
        scope.call(method("notify"), null, id) { isPassed = true }
        return isPassed
    }

    @Test fun `leaves them out everywhere`() {
        assertEquals(listOf("a"), scope.load("a", "b"))
        assertEquals(listOf("a", "c"), addresses("a", "b", "c"))
        val part = FoundPart(listOf(FoundEntry("text", "a"), FoundEntry("text", "2@chatroom"), FoundEntry("b or not", null)))
        scope.call(method("found"), part)
        assertEquals(listOf("a", null), part.entries.map { (it as FoundEntry).id })
        assertEquals(listOf(true, false), listOf("a", "b").map(::announces))
        assertTrue(scope.failures.isEmpty())
    }

    @Test fun `takes what is empty or has nothing to hide as it is`() {
        assertEquals(emptyList<String>(), addresses())
        val found = listOf(FoundEntry("text", "a"))
        val part = FoundPart(found)
        scope.call(method("found"), part)
        assertSame(found, part.entries)
        scope.call(method("found"), FoundPart(emptyList()))
        assertTrue(scope.failures.isEmpty())
    }

    @Test fun `shows them until the user leaves WeChat, without notifications`() {
        addresses("b")
        scope.tap(Hide.show)
        assertEquals(listOf(listOf(list, null, 1, null)), WeChat.refreshed)
        assertEquals(listOf("b"), addresses("b"))
        assertEquals(false, announces("b"))
        // Another Activity of WeChat comes.
        scope.front = Activity()
        scope.fronts.forEach { it(Activity(), false) }
        scope.runPosted()
        assertEquals(listOf("b"), addresses("b"))
        scope.front = null
        scope.fronts.forEach { it(Activity(), false) }
        scope.runPosted()
        assertEquals(emptyList<String>(), addresses("b"))
    }

    @Test fun `follows the option and shows all again when it ends`() {
        addresses("a")
        scope.change(Hide.peers, listOf("a"))
        assertEquals(listOf("b"), addresses("a", "b"))
        assertEquals(1, WeChat.refreshed.size)
    }
}
