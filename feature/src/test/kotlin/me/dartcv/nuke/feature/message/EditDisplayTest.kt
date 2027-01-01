package me.dartcv.nuke.feature.message

import android.view.View
import android.widget.TextView
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.chat.FakeChat
import me.dartcv.nuke.feature.chat.FakeChat.show
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.ChatScreenQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class EditDisplayTest {
    private class Text : View(null) {
        var shown = ""
        @Suppress("UNUSED_PARAMETER")
        fun put(text: CharSequence, type: TextView.BufferType, isOpen: Boolean?) = Unit.also { shown = text.toString() }
    }

    private val put = Text::class.java.declaredMethods.single { it.name == "put" }
    private val menu = MessageMenuStandIn()
    private val scope = FakeScope(menu.results + FakeChat.queries + mapOf(ChatScreenQueries.ShowText to put)).apply { showsDialogs = true }
    private val text = Text()
    private val views = FakeChat.Views(main = text)
    private val row = FakeChat.Group(text, views = views)

    /** As WeChat: fills the row, and puts the text there once more when its work in the background is done. */
    private fun fill(message: TableMessage): String {
        text.shown = message.field_content
        with(scope) { show(message, views, row) }
        scope.call(put, message.field_content, TextView.BufferType.NORMAL, null, receiver = text) { text.put(it[0] as CharSequence, TextView.BufferType.NORMAL, null) }
        return text.shown
    }

    private fun edit(message: TableMessage, button: Int, typed: String = "") {
        menu.open(scope, message)
        menu.tap(scope, R.string.menu_edit_display)
        scope.runPosted()
        scope.dialogs.last().answer(button, emptyList(), typed)
        scope.runPosted()
    }

    @Test fun showsOtherWordsInTheRowsOfOneMessage() {
        with(EditDisplay) { scope.install() }
        scope.runPosted()
        val first = TableMessage(1, "first", field_msgId = 1)
        val second = TableMessage(1, "second", field_msgId = 2)
        assertEquals("first", fill(first))
        edit(first, button = 1, typed = "other")
        assertEquals(listOf("other", "second", "other"), listOf(fill(first), fill(second), fill(first)))
        assertEquals("WeChat's message stays", "first", first.field_content)
        // Between closing and changing there is now the way back.
        edit(first, button = 1)
        assertEquals(listOf("other", 3), scope.dialogs.last().let { listOf(it.input?.text, it.buttons.size) })
        assertEquals("first", fill(first))
    }
}
