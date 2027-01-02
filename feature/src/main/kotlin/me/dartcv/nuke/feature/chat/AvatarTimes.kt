package me.dartcv.nuke.feature.chat

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.RelativeLayout
import android.widget.TextView
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.common.AddedViews
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.isNight

/** Main thread. A small line over the upper edge of each avatar in a chat. It stands in WeChat's frame for the avatar, and is hidden with it. */
internal class AvatarTimes(scope: FeatureScope) {
    private class Label(context: Context) : TextView(context)

    private val added = AddedViews(scope)

    /** The frame is of WeChat's own class, which is a RelativeLayout. It is used again for other messages, and its label with it. */
    fun write(frame: RelativeLayout, text: String?) {
        val old = (0 until frame.childCount).firstNotNullOfOrNull { frame.getChildAt(it) as? Label }
        old?.visibility = if (text == null) View.GONE else View.VISIBLE
        if (text == null) return
        val label = old ?: newLabel(frame)
        label.setTextColor(if (frame.context.isNight) Color.WHITE else DARK)
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, MOST_SP)
        val most = label.textSize
        val size = sizeFor(frame.layoutParams.width, most, most * LEAST_SP / MOST_SP) { size ->
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
            label.paint.measureText(text)
        }
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
        label.text = text
        // WeChat may have put something over the avatar since.
        if (frame.getChildAt(frame.childCount - 1) !== label) label.bringToFront()
    }

    private fun newLabel(frame: RelativeLayout): TextView {
        val label = Label(frame.context)
        label.gravity = Gravity.CENTER
        label.includeFontPadding = false
        // With maxLines alone a date would push the time to a second line, which is not seen.
        label.isSingleLine = true
        label.layoutParams = RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            addRule(RelativeLayout.ALIGN_PARENT_TOP)
            topMargin = -frame.context.dp(ABOVE_DP).toInt()
        }
        added.add(label, frame)
        return label
    }

    companion object {
        /** How far the line stands out at the top of the row, where WeChat leaves no space for it. */
        const val ABOVE_DP = 5f
        private const val MOST_SP = 11f
        private const val LEAST_SP = 7f
        private val DARK = Color.rgb(17, 18, 17)

        /** The greatest size in steps of a pixel at which a text that is [widthAt] wide fits into [room], but never less than [least]. */
        fun sizeFor(room: Int, most: Float, least: Float, widthAt: (Float) -> Float): Float {
            var size = most
            while (room > 0 && size > least && widthAt(size) > room) size -= 1
            return size.coerceAtLeast(least)
        }
    }
}
