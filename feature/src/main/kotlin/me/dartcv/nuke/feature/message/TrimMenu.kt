package me.dartcv.nuke.feature.message

import android.view.Menu
import android.view.MenuItem
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.common.filledIcon
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MessageMenuQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.lang.ref.WeakReference

/** Leaves out items of WeChat's from the menu of a message, and puts those of the module behind one. */
@Feature(id = "message.trim_menu", category = Category.MESSAGE, hotToggle = true)
@Requires(queries = [MessageMenuQueries.Create::class, MessageMenuQueries.Select::class, MessageMenuQueries.TagMessage::class])
object TrimMenu : FeatureEntry {
    /** WeChat numbers the items by what they do, and has more than one number for some, by the type of the message. */
    enum class Item(internal vararg val ids: Int) {
        COPY(102, 141), FORWARD(108, 110, 111, 113, 142), FAVORITE(116, 126, 143), DELETE(100), SELECT(122), QUOTE(136), REMIND(134),
        TRANSLATE(124, 163, 164), RECALL(123), SEARCH(137, 170), PIN(139, 140), SPEAKER(119, 120), TO_TEXT(121), STICKERS(104, 115, 128, 135), OPEN(129),
    }

    val hidden = enumSetOption<Item>()
    val together = boolOption(default = false)

    /** The module's items have the ids of its strings, which begin with the number of its resources. WeChat's are small numbers. */
    private val MODULE = R.string.menu_more ushr 24

    override fun FeatureScope.install() {
        val select = queries.method(MessageMenuQueries.Select)
        // The menu no longer holds what is gathered, so the message's view does; from here either would keep the page alive.
        var shown: Pair<WeakReference<MenuItem>, WeakReference<List<MenuItem>>>? = null
        onMessageMenu(priority = LAST) { menu, _, view ->
            config[hidden].forEach { item -> item.ids.forEach(menu::removeItem) }
            shown = null
            val gathered = if (config[together]) menu.items().filter { it.itemId ushr 24 == MODULE } else emptyList()
            if (gathered.size < 2) return@onMessageMenu
            val group = gathered.first().groupId
            gathered.forEach { menu.removeItem(it.itemId) }
            val more = menu.add(group, R.string.menu_more, 0, Strings.get(R.string.menu_more)).apply {
                view.context?.filledIcon("more")?.let { if (it != 0) setIcon(it) }
            }
            view.setTag(R.string.menu_more, gathered)
            shown = WeakReference(more) to WeakReference(gathered)
        }
        before(MessageMenuQueries.Select) {
            val (more, gathered) = shown ?: return@before
            if (args[0] !== more.get()) return@before
            val listener = receiver
            val arguments = Array(args.size) { args[it] }
            val items = gathered.get() ?: return@before
            post {
                ui.dialog {
                    DialogContent(
                        title = Strings.get(R.string.menu_more),
                        items = items.map { it.title.toString() },
                        buttons = listOf(DialogButton(Strings.get(R.string.web_cancel))),
                        // As if the item itself had been tapped, which the feature that it belongs to waits for.
                        onItem = { Members.invoke(select, listener, *arguments.also { all -> all[0] = items[it] }) },
                    )
                }
            }
        }
    }

    private const val LAST = 1_000

    private fun Menu.items() = List(size(), ::getItem)
}
