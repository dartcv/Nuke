package me.dartcv.nuke.feature.message

import android.app.Activity
import android.content.Intent
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.MessageLimitQueries
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.CopyOnWriteArraySet

class MessageLimitsTest {
    class Page {
        @JvmField var selected: CopyOnWriteArraySet<Any?> = CopyOnWriteArraySet((1..100).toList())
        private val shown = ArrayList<Int>()

        fun toggle(id: Any): Boolean {
            if (id in selected) selected.remove(id) else {
                if (selected.size >= 100) return false
                selected.add(id)
            }
            shown += selected.size
            return true
        }

        fun up(may: Boolean) = Unit.also { shown += if (may) 1 else 0 }
        fun down(may: Boolean) = up(may)
        fun takeShown() = shown.toList().also { shown.clear() }
    }

    private class Contacts(private val intent: Intent) : Activity() {
        override fun getIntent() = intent
        public override fun onCreate(state: android.os.Bundle?) = Unit
    }

    private class Limited(private var limit: Int) : Intent() {
        override fun getIntExtra(name: String, other: Int) = limit
        override fun putExtra(name: String, value: Int): Intent = apply { limit = value }
    }

    private fun method(name: String) = Page::class.java.declaredMethods.single { it.name == name }

    @Test fun selectsMoreThanAHundred() {
        val toggle = method("toggle")
        val scope = FakeScope(
            mapOf(
                MessageLimitQueries.Toggle to toggle, MessageLimitQueries.Selected to Page::class.java.getField("selected"),
                MessageLimitQueries.SelectUpTo to listOf(method("up"), method("down")),
            ),
        ).apply { with(NoSelectLimit) { install() } }
        val page = Page()
        fun press(id: Int) = scope.call(toggle, id, receiver = page) { page.toggle(it[0]!!) }
        assertEquals(listOf(true, true, true, true), listOf(press(101), press(102), press(101), press(103)))
        assertEquals("the true number is shown", listOf(101, 102, 101, 102), page.takeShown())
        scope.call(method("up"), false, receiver = page) { page.up(it[0] as Boolean) }
        assertEquals(listOf(1), page.takeShown())
        assertEquals("only WeChat's own question is misled", 102, page.selected.size)
    }

    @Test fun onlyForwardingLosesItsLimit() {
        val open = Contacts::class.java.getDeclaredMethod("onCreate", android.os.Bundle::class.java)
        val scope = FakeScope(mapOf(MessageLimitQueries.ContactPage to open, MessageLimitQueries.IsFull to method("toggle")))
        with(NoForwardLimit) { scope.install() }
        val limits = listOf(9, 40).map { limit ->
            val page = Contacts(Limited(limit))
            scope.call(open, null, receiver = page)
            page.intent.getIntExtra("", 0)
        }
        assertEquals(listOf(Int.MAX_VALUE, 40), limits)
    }
}
