package me.dartcv.nuke.feature.chat

import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.View
import java.util.WeakHashMap
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.common.ViewLook
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.isNight
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Shows the title bar of a chat as a card with rounded corners, a small distance from the sides, like the input bar below it. */
@Feature(id = "chat.floating_header", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatInputQueries.SetPeer::class])
object FloatingHeader : FeatureEntry {
    val radius = intOption(default = 24, range = 0..40)
    val margin = intOption(default = 12, range = 0..40)
    val shadow = intOption(default = 4, range = 0..12)

    private const val GAP_DP = 4f

    override fun FeatureScope.install() {
        val changed = WeakHashMap<View, ViewLook>()
        fun apply(activity: android.app.Activity) {
            val bar = headerOf(activity.window?.decorView) ?: return
            val look = changed.getOrPut(bar) { ViewLook(bar) }
            val context = bar.context
            val color = (look.background as? ColorDrawable)?.color?.takeIf { it ushr 24 == 0xFF }
                ?: if (context.isNight) 0xFF1E1E1E.toInt() else 0xFFF7F7F7.toInt()
            val side = context.dp(config[margin].toFloat()).toInt()
            val gap = context.dp(GAP_DP).toInt()
            val card = GradientDrawable().apply {
                this.color = ColorStateList.valueOf(color)
                cornerRadius = context.dp(config[radius].toFloat())
            }
            bar.background = InsetDrawable(card, side, gap, side, gap)
            bar.setPadding(look.left + side, look.top, look.right + side, look.bottom)
            bar.elevation = context.dp(config[shadow].toFloat())
        }
        fun applyOpen() = ui.activity?.let(::apply)
        after(ChatInputQueries.SetPeer) { applyOpen() }
        post { applyOpen() }
        config.onChange { applyOpen() }
        onCloseUi { for ((view, look) in changed) look.restore(view) }
    }

    /** The bar at the top of a chat, if the page has one of the two Android bar classes. */
    internal fun headerOf(root: View?): View? {
        if (root == null) return null
        val found = root.tree().filter { it.isShown }.toList()
        return found.firstOrNull { it.javaClass.name.endsWith("ActionBarContainer") }
            ?: found.firstOrNull { it.javaClass.name.endsWith("Toolbar") }
    }
}
