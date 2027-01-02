package me.dartcv.nuke.feature.chat

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.hook.Outcome
import java.lang.reflect.Field
import java.util.WeakHashMap

/** A row of a chat with the message that it shows from now on. What WeChat holds the row's views in names them the same in every version. */
internal class ChatRow(val view: View, val message: StoredMessage, private val binder: Any?, val position: Int) {
    private val views: Any? = view.tag

    val avatar: View? get() = viewNamed("avatarIV")

    /** The place of the avatar, which WeChat shows or hides with it. */
    val avatarFrame: View? get() = viewNamed("avatarMask") ?: avatar

    /** Whether the avatar is to be seen; WeChat hides it or the frame. */
    val showsAvatar: Boolean get() = avatar?.visibility == View.VISIBLE && avatarFrame?.visibility == View.VISIBLE

    /** Above the message: the time, where WeChat shows one. */
    val time: TextView? get() = viewNamed("timeTV") as TextView?

    /** The sender's name in a group. */
    val name: TextView? get() = viewNamed("userTV") as TextView?

    /** What the user holds for the menu of the message; null for a notice, which has none. */
    val content: View? get() = views?.let { Members.call(it, "getMainContainerView") as View? }

    /** The message above this one; null when there is none, or none that is loaded. [adapter] is [ChatScreenQueries.RowAdapter]. */
    fun messageAbove(adapter: Field): StoredMessage? = Members.call(checkNotNull(adapter.get(binder)), "getItem", position - 1)?.let(::StoredMessage)

    /** The last message of the chat that is loaded; [adapter] as above. */
    fun lastMessage(adapter: Field): StoredMessage {
        val messages = checkNotNull(adapter.get(binder))
        return StoredMessage(checkNotNull(Members.call(messages, "getItem", Members.call(messages, "getCount") as Int - 1)))
    }

    private fun viewNamed(name: String): View? = views?.let { Members.fieldOrNull(it, name) as View? }
}

/**
 * Main thread. [bound] hears of each message that a row shows from now on, whole or changed; WeChat uses rows again for other
 * messages. Also does what [refillRowsOnChange] does.
 * Needs BindRow, RowMessage, ListAdapter and Talker of [ChatScreenQueries].
 */
internal fun FeatureScope.watchRows(priority: Int = HookService.DEFAULT_PRIORITY, bound: (ChatRow) -> Unit) {
    val message = queries.field(ChatScreenQueries.RowMessage)
    val parts = WeakHashMap<Class<*>, Field>()
    after(ChatScreenQueries.BindRow, priority = priority) {
        if (outcome !is Outcome.Returned) return@after
        val holder = args[0] ?: return@after
        val shown = args[1] ?: return@after
        val part = parts.getOrPut(shown.javaClass) { fieldOf(shown.javaClass, message.declaringClass) }.get(shown)
        bound(ChatRow(Members.fieldOrNull(holder, "itemView") as View, StoredMessage(checkNotNull(message.get(part))), receiver, args[2] as Int))
    }
    refillRowsOnChange()
}

// For watchRows. After a call, the lowest priority is the first.

/** Who decides what a row shows at all does so before others write into it. */
internal const val LAYOUT_PRIORITY = HookService.DEFAULT_PRIORITY - 1

/** Who adds to a text that others may have written. */
internal const val ADDITION_PRIORITY = HookService.DEFAULT_PRIORITY + 1

/**
 * Main thread. What a feature adds to the empty space at the top of rows, or takes from it with less than 0, until it ends. Each feature
 * takes back only its own part, so that several can do this to one row.
 */
internal class TopSpace(scope: FeatureScope) {
    private val parts = WeakHashMap<View, Int>()

    init {
        scope.onCloseUi { for (row in parts.keys.toList()) set(row, 0) }
    }

    operator fun set(row: View, px: Int) {
        val change = px - (parts[row] ?: 0)
        if (change == 0) return
        if (px == 0) parts.remove(row) else parts[row] = px
        row.setPadding(row.paddingLeft, row.paddingTop + change, row.paddingRight, row.paddingBottom)
        // Added space is there to be drawn into.
        (row as? ViewGroup)?.clipToPadding = px <= 0
    }
}

/** Fills the rows of the chat on the screen anew when this begins, when an option changes and when the feature ends. Needs ListAdapter and Talker. */
internal fun FeatureScope.refillRowsOnChange() {
    post { refillRows() }
    config.onChange { refillRows() }
    onCloseUi { refillRows() }
}

/** Main thread. WeChat fills the rows of the chat on the screen anew. */
internal fun FeatureScope.refillRows() {
    openChat()?.let { Members.call(it.adapter, "notifyDataSetChanged") }
}
