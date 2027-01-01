package me.dartcv.nuke.feature.common

import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup

/** This view and all below it. */
internal fun View.tree(): Sequence<View> = sequence {
    yield(this@tree)
    if (this@tree is ViewGroup) for (i in 0 until childCount) yieldAll(getChildAt(i).tree())
}

/** The first view of [type] below this one that the user can see. */
internal fun View.shown(type: Class<*>): View? = tree().firstOrNull { type.isInstance(it) && it.isShown }

internal fun Context.dp(value: Float): Float = value * resources.displayMetrics.density

/** Whether [this] shows WeChat in its dark colors. */
internal val Context.isNight: Boolean get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

/** How [view] looks now, to give that back to it later. */
internal class ViewLook(view: View) {
    val background: Drawable? = view.background
    val left = view.paddingLeft
    val top = view.paddingTop
    val right = view.paddingRight
    val bottom = view.paddingBottom
    private val elevation = view.elevation

    fun restore(view: View) {
        view.background = background
        // After the background, which may bring a padding of its own.
        view.setPadding(left, top, right, bottom)
        view.elevation = elevation
    }
}
