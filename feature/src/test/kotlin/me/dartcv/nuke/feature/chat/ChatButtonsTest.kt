package me.dartcv.nuke.feature.chat

import android.view.View
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.ChatInputQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatButtonsTest {
    private object Bar {
        @JvmStatic @Suppress("UNUSED_PARAMETER") fun name(button: View, id: String) = Unit
    }

    private class Button : View(null) {
        var hold: OnLongClickListener? = null
        override fun setOnLongClickListener(listener: OnLongClickListener?) = Unit.also { hold = listener }
    }

    private val name = Bar::class.java.getDeclaredMethod("name", View::class.java, String::class.java)
    private val scope = FakeScope(FakeChat.queries + (ChatInputQueries.NameButton to name))

    private fun button(id: String) = Button().also { scope.call(name, it, id) }

    /** WeChat shows only one of the two: the send button as soon as there is a text, or always the plus button if its enter key sends. */
    @Test fun whatTakesTheTextIsOnBothButtonsAtItsPlace() {
        scope.onHoldWritten(1) { _, _ -> }
        val buttons = listOf("chat_plus_btn", "chat_send_btn", "chat_emoji_button").map(::button)
        assertEquals(listOf(true, true, false), buttons.map { it.hold != null })
        scope.close()
        assertEquals(listOf(false, false, false), buttons.map { it.hold != null })
    }

    @Test fun otherThingsLeaveTheSendButtonAlone() {
        scope.onHold(ChatButton.PLUS, 1) { _, _ -> }
        assertEquals(listOf(true, false), listOf("chat_plus_btn", "chat_send_btn").map { button(it).hold != null })
        scope.close()
    }
}
