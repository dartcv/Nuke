package me.dartcv.nuke.feature.home

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.transition.Fade
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.hostIcon
import me.dartcv.nuke.feature.common.isNight

/** A part of the window, in pixels. */
internal data class Area(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val middle: Int get() = (left + right) / 2
}

/** [icon] is the name of one of WeChat's drawables without its beginning "icons_". */
internal class MenuEntry(val title: String, val icon: String, val onTap: () -> Unit)

internal data class MenuPlace(val left: Int, val top: Int, val height: Int, val isAbove: Boolean)

/**
 * Where a menu goes on [page]: in line with [button] at its side, and above it unless there is more room below and only that is enough.
 * What does not fit is for scrolling.
 */
internal fun placeMenu(button: Area, page: Area, width: Int, height: Int, gap: Int): MenuPlace {
    val above = button.top - gap - page.top
    val below = page.bottom - gap - button.bottom
    val isAbove = above >= minOf(height, below)
    val shown = height.coerceAtMost(maxOf(if (isAbove) above else below, 0))
    val left = if (button.middle > page.middle) button.right - width else button.left
    return MenuPlace(
        left.coerceIn(page.left, maxOf(page.left, page.right - width)),
        if (isAbove) button.top - gap - shown else button.bottom + gap,
        shown,
        isAbove,
    )
}

/** The menu of the quick button: a round button with its name for each entry, the first one nearest. A tap beside it closes it. Main thread. */
internal class QuickMenu {
    private var open: PopupWindow? = null

    fun close() {
        open?.dismiss()
    }

    /** [button] is right on the page that the menu has for itself. */
    fun show(button: View, entries: List<MenuEntry>) {
        close()
        val context = button.context
        val page = (button.parent as View).let { view ->
            val (left, top) = IntArray(2).also(view::getLocationInWindow)
            Area(left, top, left + view.width, top + view.height)
        }
        // The shadows need room around the entries, which are in the middle below the larger button.
        val edge = context.dp(8f).toInt()
        val beside = edge - (button.width - context.dp(SIZE_DP).toInt()) / 2
        val left = page.left + button.x.toInt()
        val top = page.top + button.y.toInt()
        val around = Area(left - beside, top, left + button.width + beside, top + button.height)

        val isAtRight = around.middle > page.middle
        val rows = entries.map { entry ->
            row(context, entry, isAtRight) {
                close()
                entry.onTap()
            }
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (isAtRight) Gravity.RIGHT else Gravity.LEFT
            setPadding(edge, edge, edge, edge)
            clipToPadding = false
            clipChildren = false
            dividerDrawable = GradientDrawable().apply { setSize(0, context.dp(SPACE_DP).toInt()) }
            showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
            for (row in rows) addView(row, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            setOnClickListener { close() }
            measure(View.MeasureSpec.makeMeasureSpec(page.right - page.left, View.MeasureSpec.AT_MOST), View.MeasureSpec.UNSPECIFIED)
        }
        val place = placeMenu(around, page, column.measuredWidth, column.measuredHeight, context.dp(SPACE_DP).toInt() - edge)
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(column)
        }
        if (place.isAbove) {
            column.removeAllViews()
            rows.asReversed().forEach(column::addView)
            scroll.post { scroll.scrollTo(0, column.height) }
        }
        open = PopupWindow(scroll, column.measuredWidth, place.height, true).apply {
            enterTransition = Fade().setDuration(FADE_MS)
            exitTransition = Fade().setDuration(FADE_MS)
            setOnDismissListener {
                open = null
                button.animate().rotation(0f).setDuration(FADE_MS)
            }
            showAtLocation(button, Gravity.TOP or Gravity.LEFT, place.left, place.top)
        }
        // The plus becomes a cross.
        button.animate().rotation(45f).setDuration(FADE_MS)
    }

    private fun row(context: Context, entry: MenuEntry, isAtRight: Boolean, onTap: () -> Unit) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        val name = TextView(context).apply {
            text = entry.title
            textSize = 14f
            maxLines = 1
            setTextColor(if (context.isNight) 0xCCFFFFFF.toInt() else 0xE6000000.toInt())
            val side = context.dp(12f).toInt()
            val inside = context.dp(7f).toInt()
            setPadding(side, inside, side, inside)
            background = surface(context) { cornerRadius = context.dp(10f) }
        }
        val icon = ImageView(context).apply {
            setImageResource(context.hostIcon(entry.icon))
            setColorFilter(QuickButton.GREEN)
            val inside = context.dp(9f).toInt()
            setPadding(inside, inside, inside, inside)
            background = surface(context) { shape = GradientDrawable.OVAL }
        }
        val size = context.dp(SIZE_DP).toInt()
        val space = context.dp(8f).toInt()
        val nameSize = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { setMargins(if (isAtRight) 0 else space, 0, if (isAtRight) space else 0, 0) }
        addView(name, nameSize)
        addView(icon, if (isAtRight) 1 else 0, LinearLayout.LayoutParams(size, size))
        for (part in listOf(name, icon)) {
            part.elevation = context.dp(3f)
            part.isDuplicateParentStateEnabled = true
        }
        setOnClickListener { onTap() }
    }

    private fun surface(context: Context, change: GradientDrawable.() -> Unit): Drawable {
        val shape = GradientDrawable().apply {
            setColor(if (context.isNight) 0xFF2C2C2C.toInt() else 0xFFFFFFFF.toInt())
            change()
        }
        return RippleDrawable(ColorStateList.valueOf(0x33808080), shape, null)
    }

    private companion object {
        const val SIZE_DP = 40f
        const val SPACE_DP = 10f
        const val FADE_MS = 120L
    }
}
