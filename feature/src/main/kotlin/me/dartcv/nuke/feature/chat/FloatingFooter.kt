package me.dartcv.nuke.feature.chat

import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.View
import android.widget.LinearLayout
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.common.ViewLook
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.isNight
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.shown
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.util.WeakHashMap

/**
 * Shows the line with the input field as a card. The card lies within the height that the line has anyway: WeChat reckons with
 * that height when the keyboard and the panels move.
 */
@Feature(id = "chat.floating_footer", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatInputQueries.SetPeer::class, ChatInputQueries.Editor::class])
object FloatingFooter : FeatureEntry {
    val radius = intOption(default = 24, range = 0..40)
    val margin = intOption(default = 12, range = 0..40)
    val shadow = intOption(default = 4, range = 0..12)

    /** Above and below the card, for the shadow. */
    private const val GAP_DP = 4f

    override fun FeatureScope.install() {
        val editor = queries.method(ChatInputQueries.Editor)
        val changed = WeakHashMap<View, ViewLook>()
        fun apply(bar: View) {
            val field = Members.invoke(editor, bar) as? View ?: return
            val around = generateSequence(field.parent as? View) { it.parent as? View }.takeWhile { it !== bar }.toList()
            val line = lineOf(around) ?: return
            val behind = around.drop(around.indexOf(line) + 1)
            for (view in behind + line) changed.getOrPut(view) { ViewLook(view) }
            val context = line.context
            val color = behind.firstNotNullOfOrNull { (changed.getValue(it).background as? ColorDrawable)?.color?.takeIf { color -> color ushr 24 == 0xFF } }
                ?: if (context.isNight) 0xFF1E1E1E.toInt() else 0xFFF7F7F7.toInt()
            val side = context.dp(config[margin].toFloat()).toInt()
            val gap = context.dp(GAP_DP).toInt()
            val card = GradientDrawable().apply {
                this.color = ColorStateList.valueOf(color)
                cornerRadius = context.dp(config[radius].toFloat())
            }
            val before = changed.getValue(line)
            line.background = InsetDrawable(card, side, gap, side, gap)
            // After the background, which brings a padding of its own.
            line.setPadding(before.left + side, before.top, before.right + side, before.bottom)
            line.elevation = context.dp(config[shadow].toFloat())
            for (view in behind) view.background = null
        }
        fun applyToOpenChat() = ui.activity?.window?.decorView?.shown(editor.declaringClass)?.let(::apply)
        after(ChatInputQueries.SetPeer) { apply(receiver as View) }
        post { applyToOpenChat() }
        config.onChange { applyToOpenChat() }
        onCloseUi { for ((view, look) in changed) look.restore(view) }
    }

    /** The outermost of the views [around] the field that puts its parts side by side: the field and the buttons beside it. */
    internal fun lineOf(around: List<View>): View? = around.lastOrNull { it is LinearLayout && it.orientation == LinearLayout.HORIZONTAL }
}
