package me.dartcv.nuke.feature.home

import android.view.Menu
import android.view.MenuItem
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ConversationMenuQueries
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.arg
import java.lang.reflect.Modifier

/**
 * Adds an item to the menu that a long press on a conversation in the list opens. [id] is a string of the module and tells the
 * item from others. [title] gets the id of the conversation; null leaves the item out. [onTap] gets the same on the main thread
 * after the menu has gone. A feature that uses this names all of [ConversationMenuQueries] in @Requires.
 */
internal fun FeatureScope.addToConversationMenu(id: Int, title: (String) -> String? = { Strings.get(id) }, onTap: (String) -> Unit) {
    val create = queries.method(ConversationMenuQueries.Create)
    val pressed = create.declaringClass.instanceFields { it == String::class.java }.single { !Modifier.isFinal(it.modifiers) }
    var conversation = ""
    after(create) {
        if (outcome !is Outcome.Returned) return@after
        val menu = arg<Menu>(0)
        // WeChat opens no menu without items of its own, for example when it does not know the contact.
        if (menu.size() == 0) return@after
        conversation = pressed.get(receiver) as String? ?: return@after
        menu.add(menu.getItem(0).groupId, id, 0, title(conversation) ?: return@after)
    }
    before(ConversationMenuQueries.Select) {
        if (arg<MenuItem>(0).itemId != id) return@before
        returnEarly(null)
        val tapped = conversation
        post { onTap(tapped) }
    }
}
