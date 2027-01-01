package me.dartcv.nuke.feature.contacts

import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.ContactListQueries
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.lang.reflect.Field
import java.util.WeakHashMap

/** The end of the address book shows another number of friends. WeChat's own view has a way to show one that it does not count. */
@Feature(id = "contacts.friend_count", category = Category.CONTACTS, hotToggle = true)
@Requires(queries = [ContactListQueries.CountMeasured::class, ContactListQueries.SetCount::class, ConversationListQueries.MainScreen::class])
object FriendCount : FeatureEntry {
    val count = intOption(default = 5000, range = 0..99_999)

    override fun FeatureScope.install() {
        val setCount = queries.method(ContactListQueries.SetCount)
        val mainScreen = queries.method(ConversationListQueries.MainScreen).returnType
        val flags = setCount.declaringClass.instanceFields { it == Boolean::class.javaPrimitiveType }
        /** With the flag that keeps the view from counting. */
        val changed = WeakHashMap<View, Field>()

        // The lists of groups and others have the same view on pages of their own.
        before(ContactListQueries.CountMeasured) {
            val view = receiver as View
            if (view in changed || !view.isOn(mainScreen)) return@before
            val unset = flags.filter { !it.getBoolean(view) }
            if (unset.isEmpty()) return@before
            Members.invoke(setCount, view, config[count])
            // None when WeChat had set a number itself.
            changed[view] = unset.singleOrNull { it.getBoolean(view) } ?: return@before
        }
        config.onChange { for (view in changed.keys) Members.invoke(setCount, view, config[count]) }
        onCloseUi {
            for ((view, flag) in changed) {
                flag.setBoolean(view, false)
                view.requestLayout()
            }
        }
    }
}
