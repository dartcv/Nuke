package me.dartcv.nuke.feature.chat

import android.view.View
import android.view.inputmethod.BaseInputConnection
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.ChatInputQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class RemoveQuoteTest {
    class Field(var text: String)

    class Bar : View(null) {
        val field = Field("")
        var quote = 5L
        fun editor() = field
        fun quoted() = quote
        fun showQuote(show: Boolean, forget: Boolean) = Unit.also { if (!show && forget) quote = 0 }
        override fun isShown() = true
    }

    private val bar = Bar()
    private var now = 1_000L
    private val delete = BaseInputConnection::class.java.getMethod("deleteSurroundingText", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
    private val scope = FakeScope(
        mapOf(
            ChatInputQueries.Editor to Bar::class.java.getDeclaredMethod("editor"),
            ChatInputQueries.QuotedId to Bar::class.java.getDeclaredMethod("quoted"),
            ChatInputQueries.ShowQuote to Bar::class.java.getDeclaredMethod("showQuote", Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType),
        ),
    ).also { with(RemoveQuote) { it.installWith({ now }) { bar } } }

    private fun delete(after: Long): Long {
        now += after
        scope.call(delete, 1, 0) { true }
        return bar.quote
    }

    @Test fun removesTheQuoteOfAnEmptyField() = assertEquals(0L, delete(after = 0))

    @Test fun deletesTheTextFirst() {
        bar.field.text = "a"
        assertEquals(5L, delete(after = 1_000))
        bar.field.text = ""
        assertEquals(0L, delete(after = 1_000))
    }

    @Test fun keepsTheQuoteWhileTheKeyIsHeld() {
        bar.field.text = "a"
        delete(after = 1_000)
        bar.field.text = ""
        assertEquals(5L, delete(after = 50))
        assertEquals(5L, delete(after = 50))
        assertEquals(0L, delete(after = 500))
    }
}
