package me.dartcv.nuke.feature.contacts

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.RelativeLayout
import android.widget.TextView
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.ProfileQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.util.WeakHashMap

/** On the last tab the user's picture stands in the middle, with the name and the id below it. */
@Feature(id = "contacts.center_card", category = Category.CONTACTS, hotToggle = true)
@Requires(queries = [ProfileQueries.FillCard::class, ProfileQueries.CardName::class])
object CenterCard : FeatureEntry {
    private const val SPACE_DP = 12f

    override fun FeatureScope.install() {
        val nameType = queries.clazz(ProfileQueries.CardName)
        // WeChat fills the same view again and again.
        val changed = WeakHashMap<View, Look>()
        after(ProfileQueries.FillCard) {
            val view = args[0] as View
            if (view !in changed) changed[view] = (cardIn(view, nameType) ?: return@after).center()
        }
        onCloseUi { for ((view, look) in changed) cardIn(view, nameType)?.restore(look) }
    }

    /** How a card looked before. It must not lead to a view, as those would stay in memory with it. */
    private class Look(val picture: ViewGroup.LayoutParams, val lines: ViewGroup.LayoutParams, val nameGravity: Int, val idGravity: Int, val right: Int)

    /** Two [lines], with the name and the id at their beginning, stand in a box to the right of the [picture]; all of it is in [frame]. */
    private class Card(val name: View, val id: TextView, val lines: RelativeLayout, val picture: View, val frame: ViewGroup) {
        fun center(): Look {
            val look = Look(picture.layoutParams, lines.layoutParams, Members.call(name, "getGravity") as Int, id.gravity, frame.paddingRight)
            picture.layoutParams = RelativeLayout.LayoutParams(look.picture as RelativeLayout.LayoutParams).apply {
                addRule(RelativeLayout.CENTER_HORIZONTAL)
                rightMargin = 0
                marginEnd = 0
            }
            lines.layoutParams = RelativeLayout.LayoutParams(look.lines as RelativeLayout.LayoutParams).apply {
                for (rule in listOf(RelativeLayout.RIGHT_OF, RelativeLayout.ALIGN_TOP, RelativeLayout.CENTER_VERTICAL)) removeRule(rule)
                addRule(RelativeLayout.BELOW, picture.id)
                width = ViewGroup.LayoutParams.MATCH_PARENT
                topMargin = contextOf(name)?.dp(SPACE_DP)?.toInt() ?: 0
            }
            setGravity(Gravity.CENTER, Gravity.CENTER)
            frame.setPadding(frame.paddingLeft, frame.paddingTop, frame.paddingLeft, frame.paddingBottom)
            return look
        }

        fun restore(look: Look) {
            picture.layoutParams = look.picture
            lines.layoutParams = look.lines
            setGravity(look.nameGravity, look.idGravity)
            frame.setPadding(frame.paddingLeft, frame.paddingTop, look.right, frame.paddingBottom)
        }

        private fun setGravity(ofName: Int, ofId: Int) {
            Members.call(name, "setGravity", ofName)
            id.gravity = ofId
        }
    }

    /** Null when the card is built in another way. */
    private fun cardIn(view: View, nameType: Class<*>): Card? {
        val views = view.tree().toList()
        fun above(child: View?): ViewGroup? = views.firstOrNull { it is ViewGroup && child in it.children() } as ViewGroup?
        val name = views.firstOrNull(nameType::isInstance) ?: return null
        val lines = above(above(name)) as? RelativeLayout ?: return null
        val card = above(lines) as? RelativeLayout ?: return null
        val picture = card.children().firstOrNull { it is ImageView } ?: return null
        val id = (lines.getChildAt(1) as? ViewGroup)?.children()?.firstOrNull { it is TextView } as TextView? ?: return null
        return Card(name, id, lines, picture, above(card) ?: return null)
    }

    private fun ViewGroup.children(): Sequence<View> = (0 until childCount).asSequence().map(::getChildAt)
}
