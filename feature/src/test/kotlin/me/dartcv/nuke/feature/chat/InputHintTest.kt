package me.dartcv.nuke.feature.chat

import android.view.View
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.ChatInputQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class InputHintTest {
    class Editor(var text: CharSequence?) {
        fun getHint(): CharSequence? = text
    }

    @Suppress("UNUSED_PARAMETER")
    class Bar(hint: CharSequence? = null) : View(null) {
        val editor = Editor(hint)
        fun setPeer(id: String) = Unit
        fun setHint(hint: CharSequence) = Unit.also { editor.text = hint }
        fun editor() = editor
        override fun isShown() = true
    }

    private val setPeer = Bar::class.java.getDeclaredMethod("setPeer", String::class.java)
    private val scope = FakeScope(
        mapOf(
            ChatInputQueries.SetPeer to setPeer,
            ChatInputQueries.SetHint to Bar::class.java.getDeclaredMethod("setHint", CharSequence::class.java),
            ChatInputQueries.Editor to Bar::class.java.getDeclaredMethod("editor"),
        ),
    )
    private var screen: Bar? = null

    private fun open(bar: Bar) = bar.also { scope.call(setPeer, "wxid_a", receiver = it) }.editor.text

    @Test fun putsTheTextIntoChatsThatHaveNone() {
        scope.values[InputHint.text] = "Hello"
        with(InputHint) { scope.installWith { screen } }
        assertEquals("Hello", open(Bar()))
        assertEquals("Ask me", open(Bar("Ask me")))
    }

    @Test fun followsTheOptionInTheOpenChatAndLeavesNothing() {
        with(InputHint) { scope.installWith { screen } }
        val bar = Bar()
        assertEquals("", open(bar))
        screen = bar
        scope.change(InputHint.text, "Hi")
        assertEquals("Hi", bar.editor.text)
        scope.close()
        assertEquals("", bar.editor.text)
    }
}
