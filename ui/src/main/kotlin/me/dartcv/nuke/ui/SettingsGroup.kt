package me.dartcv.nuke.ui

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.RelativeLayout
import android.widget.TextView
import me.dartcv.nuke.host.reflect.Members
import java.lang.reflect.Method

/**
 * The module's group on WeChat's settings page, between the search box and WeChat's own groups: a heading and one row.
 *
 * The page is one list, whose first item holds the search box. The group stands in that item and is none of its own, because
 * WeChat reports the items that it shows to its server by name. WeChat empties the item and fills it anew whenever it comes on
 * the screen, so the group is added each time. The list makes the row, so that it looks like the others by day and by night.
 * Main thread only.
 */
internal object SettingsGroup {
    private const val PACKAGE = "com.tencent.mm.plugin.setting.ui.setting_new"
    private const val PAGE = "$PACKAGE.MainSettingsUI"
    private const val SEARCH = "$PACKAGE.settings.SettingAdditionHeaderSearch"

    fun isPage(activity: Activity): Boolean = activity.javaClass.name == PAGE

    /** Fills the item with the search box: (holder, id of the box, position). Its name is obfuscated, its parameters are not. */
    fun filler(loader: ClassLoader): Method {
        val int = Int::class.javaPrimitiveType
        val found = Class.forName(SEARCH, false, loader).declaredMethods.filter {
            val p = it.parameterTypes
            !it.isBridge && it.returnType == Void.TYPE && p.size == 3 && p[1] == int && p[2] == int
        }
        return found.singleOrNull() ?: throw NoSuchElementException("${found.size} methods fill the search box")
    }

    /** Puts the group under the search box, which was just put into the view [boxId] of [holder]. */
    fun add(holder: Any, boxId: Int, heading: CharSequence, title: CharSequence, onTap: () -> Unit) {
        val box = below(viewOf(holder)).filterIsInstance<RelativeLayout>().firstOrNull { it.id == boxId }
            ?: throw NoSuchElementException("The item has no box")
        val search = children(box).singleOrNull()?.takeIf { it.id != View.NO_ID }
            ?: throw NoSuchElementException("The box has ${box.childCount} parts, or one without an id")
        val list = Members.fieldOrNull(holder, "mOwnerRecyclerView") as? ViewGroup ?: throw NoSuchElementException("The item is in no list")
        val place = RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        place.addRule(RelativeLayout.BELOW, search.id)
        box.addView(create(list, heading, title, onTap), place)
    }

    /** A new row of the first kind in [list] that has a title. Each row brings a heading, which only the first of a group shows. */
    private fun create(list: ViewGroup, heading: CharSequence, title: CharSequence, onTap: () -> Unit): View {
        val adapter = Members.call(list, "getAdapter") ?: throw NoSuchElementException("The list has no adapter")
        val kinds = (0 until Members.call(adapter, "getItemCount") as Int).map { Members.call(adapter, "getItemViewType", it) as Int }.distinct()
        for (kind in kinds) {
            val row = viewOf(Members.call(adapter, "createViewHolder", list, kind)!!)
            val text = below(row).filterIsInstance<TextView>().firstOrNull { it.id == android.R.id.title } ?: continue
            val parts = (row as? ViewGroup)?.let(::children)?.toList().orEmpty()
            val head = parts.firstOrNull() as? TextView
            val body = parts.drop(1).firstOrNull { text in below(it) }
            if (head == null || body == null) throw NoSuchElementException("The row has no heading above its title")
            head.setText(heading, TextView.BufferType.NORMAL)
            head.visibility = View.VISIBLE
            text.setText(title, TextView.BufferType.NORMAL)
            body.setOnClickListener { onTap() }
            return row
        }
        throw NoSuchElementException("None of ${kinds.size} kinds of rows has a title")
    }

    private fun viewOf(holder: Any): View = Members.fieldOrNull(holder, "itemView") as View

    /** [view] and everything in it, each before what it contains. */
    private fun below(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (child in children(view)) yieldAll(below(child))
    }

    private fun children(group: ViewGroup): Sequence<View> = (0 until group.childCount).asSequence().map(group::getChildAt)
}
