package me.dartcv.nuke.feature.message

import android.view.Menu
import android.view.MenuItem
import android.view.View
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.filledIcon
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.arg
import java.lang.ref.WeakReference

// The menu that a long press on a message opens. WeChat fills it anew each time and draws up to fifteen items. A feature that
// uses these names all of MessageMenuQueries in @Requires.

/**
 * Adds an item to the menu of the messages that [fits] accepts. [title] is a string of the module and tells the item from those
 * of WeChat and of other features. [icon] is the name of one of WeChat's drawables without its beginning "icons_filled_".
 * [onTap] runs on the main thread after the menu has gone; it must not keep the message.
 */
fun FeatureScope.addToMessageMenu(title: Int, icon: String, fits: (StoredMessage) -> Boolean, onTap: (StoredMessage) -> Unit) {
    // WeChat need not tell when a menu goes without a tap, so nothing here may hold it.
    var shown: Pair<WeakReference<MenuItem>, StoredMessage>? = null
    onMessageMenu { menu, message, view ->
        shown = null
        if (!fits(message)) return@onMessageMenu
        // WeChat's own items have the place of the message as their group, by which it finds the message again.
        val group = if (menu.size() > 0) menu.getItem(0).groupId else 0
        val item = menu.add(group, title, 0, Strings.get(title))
        (view.context?.filledIcon(icon) ?: 0).let { if (it != 0) item.setIcon(it) }
        shown = WeakReference(item) to message
    }
    before(MessageMenuQueries.Select) {
        val (item, message) = shown ?: return@before
        if (item.get() !== arg<MenuItem>(0)) return@before
        shown = null
        post { onTap(message) }
    }
}

/**
 * Lets [change] see and remove what is in the menu of a message, whose view is the last argument. With a high [priority] it runs
 * after those who add something.
 */
fun FeatureScope.onMessageMenu(priority: Int = HookService.DEFAULT_PRIORITY, change: (Menu, StoredMessage, View) -> Unit) {
    val messageOf = queries.method(MessageMenuQueries.TagMessage)
    after(MessageMenuQueries.Create, priority = priority) {
        if (outcome !is Outcome.Returned) return@after
        val view = arg<View>(1)
        val message = view.tag?.let { Members.invoke(messageOf, it) } ?: return@after
        change(arg(0), StoredMessage(message), view)
    }
}
