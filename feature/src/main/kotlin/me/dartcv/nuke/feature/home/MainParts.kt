package me.dartcv.nuke.feature.home

import android.content.Context
import android.view.View
import android.view.ViewGroup
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.common.hostColor
import me.dartcv.nuke.feature.common.isNight
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.query.defs.MainScreenQueries
import kotlin.math.abs

/**
 * What surrounds the conversations on the main screen. [page] is theirs in [pager], and [body] all in it that holds the list. [bar]
 * is the title bar, which lies over the pages.
 */
internal class MainParts(val pager: View, val page: ViewGroup, val body: View, val bar: ViewGroup, val tabs: View?) {
    /** Whether the page is the one that the user sees, or takes more than half of the screen. */
    val isInFront: Boolean get() = isInFront(pager.scrollX, page.left, pager.width)

    companion object {
        fun isInFront(scrollX: Int, left: Int, width: Int): Boolean = abs(scrollX - left) * 2 < width
    }
}

/** Main thread; null while [list] is not on the screen. Needs Pager and TabBar of [MainScreenQueries]. */
internal fun FeatureScope.mainParts(list: View): MainParts? {
    val above = generateSequence(list) { it.parent as? View }.toList()
    val pager = above.indexOfFirst(queries.clazz(MainScreenQueries.Pager)::isInstance)
    if (pager < 2) return null
    val content = above.firstOrNull { it.id == android.R.id.content } ?: return null
    val around = content.parent as? ViewGroup ?: return null
    // A chat that opens has a bar of its own elsewhere.
    val bar = (0 until around.childCount).map(around::getChildAt).firstOrNull { it.javaClass.name == BAR } as? ViewGroup ?: return null
    val tabs = content.tree().firstOrNull(queries.clazz(MainScreenQueries.TabBar)::isInstance)
    return MainParts(above[pager], above[pager - 1] as ViewGroup, above[pager - 2], bar, tabs)
}

/** WeChat's colour of the title bar, and that of what is written on it. */
internal fun barColor(context: Context): Int = context.hostColor("BW_93", if (context.isNight) 0xFF111111.toInt() else 0xFFEDEDED.toInt())

internal fun textColor(context: Context): Int = context.hostColor("FG_0", if (context.isNight) 0xCCFFFFFF.toInt() else 0xE5000000.toInt())

/** For what matters less. */
internal fun faintColor(context: Context): Int = context.hostColor("FG_1", if (context.isNight) 0x80FFFFFF.toInt() else 0x8C000000.toInt())

private const val BAR = "androidx.appcompat.widget.ActionBarContainer"
