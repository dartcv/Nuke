package me.dartcv.nuke.feature.chat

import android.view.View
import android.widget.TextView
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.ChatScreenQueries

/** Main thread. The text that rows of a chat show. Needs MessageText, GetText and SetText of [ChatScreenQueries]. */
internal class MessageTexts(scope: FeatureScope) {
    private val type = scope.queries.clazz(ChatScreenQueries.MessageText)
    private val get = scope.queries.method(ChatScreenQueries.GetText)
    private val set = scope.queries.method(ChatScreenQueries.SetText)

    /** The view with the text that somebody wrote; null when [row] shows something else. */
    fun viewOf(row: ChatRow): View? =
        row.content?.takeIf { (row.message.type == StoredMessage.TEXT || row.message.type == StoredMessage.QUOTE) && type.isInstance(it) }

    fun read(view: View): CharSequence = Members.invoke(get, view) as CharSequence? ?: ""

    /** Shows [text] with all its spans until WeChat sets the text of the next message. */
    fun write(view: View, text: CharSequence) {
        Members.invoke(set, view, text, TextView.BufferType.SPANNABLE, true)
    }
}
