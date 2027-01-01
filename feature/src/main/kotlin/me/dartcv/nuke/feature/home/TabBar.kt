package me.dartcv.nuke.feature.home

import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.MarginLayoutParams
import android.widget.TextView
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.query.defs.MainScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The look of the bar at the bottom of the main screen. */
@Feature(id = "home.tab_bar", category = Category.HOME, hotToggle = true)
@Requires(queries = [MainScreenQueries.TabBar::class, ConversationListQueries.MainScreen::class])
object TabBar : FeatureEntry {
    /** Those after the conversations, in the order of the bar. */
    enum class Tab { CONTACTS, DISCOVER, ME }

    val rounded = boolOption(default = true)
    val labels = boolOption(default = true)
    val hidden = enumSetOption<Tab>()

    override fun FeatureScope.install() {
        val kind = queries.clazz(MainScreenQueries.TabBar)
        fun bars() = mainScreen()?.window?.decorView?.tree().orEmpty().filter(kind::isInstance)
        fun update() = bars().forEach { show(it as ViewGroup, config[rounded], config[labels], config[hidden]) }
        after(*kind.declaredConstructors) { show(receiver as ViewGroup, config[rounded], config[labels], config[hidden]) }
        config.onChange(::update)
        post { update() }
        onCloseUi { bars().forEach { show(it as ViewGroup, rounded = false, labels = true, hidden = emptySet()) } }
    }

    private fun show(bar: ViewGroup, rounded: Boolean, labels: Boolean, hidden: Set<Tab>) {
        val row = bar.getChildAt(0) as? ViewGroup ?: return
        for (i in 0 until row.childCount) {
            val tab = row.getChildAt(i)
            tab.visibility = if (isHidden(tab.tag, hidden)) View.GONE else View.VISIBLE
            // The other one is the number of unread messages, above it.
            tab.tree().filterIsInstance<TextView>().lastOrNull()?.visibility = if (labels) View.VISIBLE else View.GONE
        }
        val now = row.background
        if (rounded == now is Card) return
        row.background = if (now is Card) now.before else Card(now, bar.background, bar.context.dp(RADIUS))
        // The pages reach below the bar and show around the card.
        bar.background = (now as? Card)?.behind
        row.clipToOutline = rounded
        row.elevation = if (rounded) bar.context.dp(4f) else 0f
        val side = if (rounded) bar.context.dp(16f).toInt() else 0
        row.layoutParams = (row.layoutParams as MarginLayoutParams).apply { setMargins(side, 0, side, side / 2) }
    }

    internal fun isHidden(place: Any?, hidden: Set<Tab>): Boolean = place is Int && Tab.entries.getOrNull(place - 1) in hidden

    /** WeChat's colour with round corners; [before] is what the row had, [behind] what the bar had. */
    private class Card(val before: Drawable?, val behind: Drawable?, radius: Float) : GradientDrawable() {
        init {
            setColor((before as? ColorDrawable)?.color ?: 0)
            cornerRadius = radius
        }
    }

    private const val RADIUS = 20f
}
