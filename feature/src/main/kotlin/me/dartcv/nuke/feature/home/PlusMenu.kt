package me.dartcv.nuke.feature.home

import android.content.Context
import android.util.SparseArray
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.hostIcon
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.PlusMenuQueries
import me.dartcv.nuke.runtime.hook.Outcome

/**
 * Adds an entry to the end of the menu behind the plus sign on the main screen. [id] is a string of the module; it is the title
 * too, unless [title] gives another each time the menu opens, or null to leave the entry out. [icon] is the name of one of WeChat's drawables without its
 * beginning "icons_". [onTap] runs on the main thread after the menu has gone. A feature that uses this names all of
 * [PlusMenuQueries] in @Requires.
 */
internal fun FeatureScope.addToPlusMenu(id: Int, icon: String, title: () -> String? = { Strings.get(id) }, onTap: () -> Unit) {
    val own = queries.method(PlusMenuQueries.OwnEntry)
    val menuClass = own.declaringClass
    val content = own.returnType.getConstructor(Int::class.java, String::class.java, String::class.java, Int::class.java, Int::class.java)
    val newItem = queries.constructor(PlusMenuQueries.NewItem)
    val items = menuClass.instanceFields { it == SparseArray::class.java }.single()
    val adapter = menuClass.instanceFields(BaseAdapter::class.java::isAssignableFrom).single()
    val context = menuClass.instanceFields { it == Context::class.java }.single()
    var place = -1

    before(PlusMenuQueries.Show) {
        val menu = receiver?.takeIf(menuClass::isInstance) ?: return@before
        place = -1
        val text = title() ?: return@before
        // WeChat may show the array that it keeps, so ours goes into a copy.
        val shown = (items.get(menu) as SparseArray<*>? ?: return@before).clone() as SparseArray<Any?>
        place = shown.size()
        shown.put(place, newItem.newInstance(content.newInstance(id, text, "", (context.get(menu) as Context).hostIcon(icon), 0)))
        items.set(menu, shown)
        (adapter.get(menu) as BaseAdapter?)?.notifyDataSetChanged()
    }
    before(PlusMenuQueries.Tap) {
        if (args[2] != place) return@before
        returnEarly(null)
        Members.invoke(queries.method(PlusMenuQueries.Hide), receiver)
        post(action = onTap)
    }
    // The menu is dark, unlike the places that these pictures are made for.
    after(adapter.type.getMethod("getView", Int::class.java, View::class.java, ViewGroup::class.java)) {
        if (args[0] != place) return@after
        val views = ((outcome as? Outcome.Returned)?.value as View? ?: return@after).tree()
        val text = views.firstNotNullOfOrNull { it as? TextView } ?: return@after
        views.firstNotNullOfOrNull { it as? ImageView }?.setColorFilter(text.currentTextColor)
    }
}
