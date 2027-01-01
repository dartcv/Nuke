package me.dartcv.nuke.feature.chat

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.drawable.Drawable
import android.view.View
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.chat.FakeChat.Views
import me.dartcv.nuke.feature.chat.FakeChat.show
import me.dartcv.nuke.feature.message.TableMessage
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.ChatScreenQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class CustomBubblesTest {
    private class Shape(private val name: String) : Drawable() {
        override fun draw(canvas: Canvas) = Unit
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("As in Android")
        override fun getOpacity() = 0
        override fun toString() = name
    }

    class Text(private var shape: Drawable?) : View(null) {
        private var color = 1
        override fun getBackground() = shape
        override fun setBackground(background: Drawable?) = Unit.also { shape = background }
        fun getCurrentTextColor() = color
        fun setTextColor(value: Int) = Unit.also { color = value }
        override fun toString() = "$shape $color"
    }

    private var night = false
    private val scope = FakeScope(FakeChat.queries + (ChatScreenQueries.MessageText to Text::class.java)).also {
        with(CustomBubbles) {
            it.installWith({ own -> if (own) CustomBubbles.Paint({ Shape("mine") }, 5) else CustomBubbles.Paint(null, null) }) { night }
        }
    }
    private val text = Text(Shape("WeChat's"))

    private fun show(isSend: Int, type: Int = StoredMessage.TEXT, view: View = text) =
        view.also { scope.show(TableMessage(field_isSend = isSend, field_type = type), Views(main = it)) }.toString()

    @Test fun everySideHasItsOwnPaintAndTheRowIsGivenBack() {
        assertEquals("mine 5", show(isSend = 1))
        assertEquals("WeChat's 1", show(isSend = 0))
        show(isSend = 1)
        scope.close()
        assertEquals("WeChat's 1", text.toString())
    }

    @Test fun whatWeChatSetsAnewStays() {
        show(isSend = 1)
        val fresh = Shape("fresh")
        text.background = fresh
        text.setTextColor(7)
        show(isSend = 0)
        assertSame(fresh, text.background)
        assertEquals("fresh 7", text.toString())
    }

    @Test fun leavesWhatIsNoBubbleAlone() {
        assertEquals("WeChat's 1", show(isSend = 1, type = StoredMessage.PICTURE))
        assertEquals("null 1", show(isSend = 1, view = Text(null)))
        scope.change(CustomBubbles.dark, false)
        night = true
        assertEquals("WeChat's 1", show(isSend = 1))
    }
}
