package me.dartcv.nuke.feature.home

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.WeakHashMap
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.isNight
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.query.defs.PageQueries
import me.dartcv.nuke.query.defs.SystemExtraQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Replaces the top bar of the conversation page by a narrow rail of shortcuts on the left, so that the list takes the
 * whole height. The shortcuts are the same as those of the side panel; pages that this WeChat does not have are left out.
 */
@Feature(id = "home.rail_layout", category = Category.HOME, hotToggle = true)
@Requires(
    queries = [ConversationListQueries.MainScreen::class, ConversationListQueries.OpenChat::class, SystemExtraQueries.Launcher::class],
)
@Optional(queries = [PageQueries.Scan::class, PageQueries.PayCode::class, PageQueries.Services::class, PageQueries.Moments::class, PageQueries.Favorites::class])
object RailLayout : FeatureEntry {
    val hideTop = boolOption(default = true)

    private class Applied(val rail: View, val hidden: Map<View, Int>, val parent: ViewGroup)

    private val applied = WeakHashMap<Activity, Applied>()

    override fun FeatureScope.install() {
        val launcher = queries.clazz(SystemExtraQueries.Launcher)
        ui.onActivity { activity, front ->
            if (front && launcher.isInstance(activity)) applyLayout(activity) else if (!front) Unit
        }
        post { ui.activity?.takeIf { launcher.isInstance(it) }?.let { applyLayout(it) } }
        config.onChange { ui.activity?.takeIf { launcher.isInstance(it) }?.let { restore(it); applyLayout(it) } }
        onCloseUi { for (activity in applied.keys.toList()) restore(activity) }
    }

    private fun FeatureScope.applyLayout(activity: Activity) {
        if (applied.containsKey(activity)) return
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val hidden = HashMap<View, Int>()
        if (config[hideTop]) {
            for (view in (activity.window?.decorView?.tree() ?: emptySequence()).toList()) {
                if (!view.isShown) continue
                val name = view.javaClass.name
                if (name.endsWith("ActionBarContainer") || name.endsWith("Toolbar")) {
                    hidden[view] = view.visibility
                    view.visibility = View.GONE
                }
            }
        }
        val night = activity.isNight
        val rail = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            val pad = activity.dp(8f).toInt()
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                cornerRadius = activity.dp(22f)
                setColor(ColorStateList.valueOf(if (night) 0xE6202020.toInt() else 0xE6FFFFFF.toInt()))
            }
            elevation = activity.dp(6f)
            tag = "nuke_home_rail"
        }
        for (shortcut in shortcuts(setOf(Shortcut.SCAN, Shortcut.PAY, Shortcut.SERVICES, Shortcut.MOMENTS, Shortcut.FAVORITES, Shortcut.CHAT, Shortcut.SETTINGS))) {
            val label = TextView(activity).apply {
                text = shortLabel(shortcut)
                textSize = 10f
                gravity = Gravity.CENTER
                maxLines = 2
                setTextColor(if (night) 0xFFD5D5D5.toInt() else 0xFF191919.toInt())
                val h = activity.dp(42f).toInt()
                layoutParams = LinearLayout.LayoutParams(activity.dp(56f).toInt(), h)
                setOnClickListener { open(shortcut) }
            }
            rail.addView(label)
        }
        val params = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            marginStart = activity.dp(4f).toInt()
        }
        content.addView(rail, params)
        applied[activity] = Applied(rail, hidden, content)
    }

    private fun shortLabel(shortcut: Shortcut): String = Strings.get(shortcut.title)

    private fun restore(activity: Activity) {
        val state = applied.remove(activity) ?: return
        (state.rail.parent as? ViewGroup)?.removeView(state.rail)
        for ((view, visibility) in state.hidden) view.visibility = visibility
    }
}
