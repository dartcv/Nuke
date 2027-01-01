package me.dartcv.nuke.feature.chat

import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.UpdateAppearance
import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.lang.ref.WeakReference

/** Draws the text of messages in the colors of the rainbow. */
@Feature(id = "chat.rainbow_text", category = Category.CHAT, hotToggle = true)
@Requires(
    queries = [
        ChatScreenQueries.BindRow::class, ChatScreenQueries.RowMessage::class, ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class,
        ChatScreenQueries.MessageText::class, ChatScreenQueries.GetText::class, ChatScreenQueries.SetText::class,
    ],
)
object RainbowText : FeatureEntry {
    val own = boolOption(default = true)
    val others = boolOption(default = true)

    /** The colors run through the text. */
    val moves = boolOption(default = true)

    private const val FRAME_MS = 50L
    private const val ROUND_MS = 4_000L
    private const val WIDTH_DP = 240f

    /** The first and the last are the same, so that one rainbow goes over into the next. */
    private val COLORS = IntArray(7) { Color.HSVToColor(floatArrayOf(it % 6 * 60f, 0.85f, 0.85f)) }

    override fun FeatureScope.install() {
        val texts = MessageTexts(this)
        watchRows { row ->
            val view = texts.viewOf(row) ?: return@watchRows
            val text = texts.read(view)
            val isColored = (text as? Spanned)?.getSpans(0, text.length, Rainbow::class.java).orEmpty().isNotEmpty()
            if (isColored || !config[if (row.message.isOwn) own else others]) return@watchRows
            val span = Rainbow(WeakReference(view), view.context.dp(WIDTH_DP), config[moves])
            texts.write(view, SpannableStringBuilder(text).apply { setSpan(span, 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE) })
        }
    }

    /** Asks [view] to be drawn again for as long as it is drawn: nothing runs for a text that nobody sees. */
    private class Rainbow(private val view: WeakReference<View>, private val width: Float, private val moves: Boolean) : CharacterStyle(), UpdateAppearance {
        private val shader = LinearGradient(0f, 0f, width, 0f, COLORS, null, Shader.TileMode.REPEAT)
        private val place = Matrix()
        private val frames = Frames(FRAME_MS)

        override fun updateDrawState(paint: TextPaint) {
            paint.shader = shader
            if (!moves) return
            val now = SystemClock.uptimeMillis()
            // One drawing asks for every line and every part of the text.
            if (!frames.isNext(now)) return
            place.setTranslate(now % ROUND_MS * width / ROUND_MS, 0f)
            shader.setLocalMatrix(place)
            view.get()?.postInvalidateDelayed(FRAME_MS)
        }
    }
}

/** Lets one call through in every [length] milliseconds. */
internal class Frames(private val length: Long) {
    private var next = Long.MIN_VALUE

    fun isNext(now: Long): Boolean = (now >= next).also { if (it) next = now + length }
}
