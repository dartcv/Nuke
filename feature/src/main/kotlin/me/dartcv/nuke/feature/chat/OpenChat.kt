package me.dartcv.nuke.feature.chat

import android.app.Activity
import android.view.View
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.common.shown
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.ChatScreenQueries
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * A chat on the screen: [list] is the view with its messages, [adapter] fills it, [context] is what all parts of the chat share.
 * Valid only as long as the chat is open: ask again instead of keeping one.
 */
internal class OpenChat(val list: View, val adapter: Any, val context: Any, private val talker: () -> String) {
    /** The id of the conversation. */
    val peer: String get() = talker()
}

/** Main thread. The chat that the user sees in [activity]; null when there is none. Needs ListAdapter and Talker of [ChatScreenQueries]. */
internal fun FeatureScope.openChat(activity: Activity? = ui.activity): OpenChat? = activity?.window?.decorView?.let(::openChatIn)

/** The same in the views of [screen]. */
internal fun FeatureScope.openChatIn(screen: View): OpenChat? {
    val adapterOf = queries.method(ChatScreenQueries.ListAdapter)
    val talker = queries.method(ChatScreenQueries.Talker)
    // The main screen may keep the views of a chat that was closed.
    val list = screen.shown(adapterOf.declaringClass) ?: return null
    val adapter = Members.invoke(adapterOf, list) ?: return null
    val context = fieldOf(adapter.javaClass, talker.declaringClass).get(adapter) ?: return null
    return OpenChat(list, adapter, context) { Members.invoke(talker, context) as String }
}

/** The field in which [owner] keeps a [type]; it has only one of them. */
internal fun fieldOf(owner: Class<*>, type: Class<*>): Field = generateSequence(owner) { it.superclass }.flatMap { it.declaredFields.asSequence() }
    .single { it.type == type && !Modifier.isStatic(it.modifiers) }.apply { isAccessible = true }

/** The part of a chat, whose [context] is that of [OpenChat], that declares [method]; null when the chat does without it. Needs Part of [ChatScreenQueries]. */
internal fun FeatureScope.chatPart(context: Any, method: Method): Any? {
    val find = queries.method(ChatScreenQueries.Part)
    val parts = fieldOf(context.javaClass, find.declaringClass).get(context)
    return method.declaringClass.interfaces.firstNotNullOfOrNull { Members.invoke(find, parts, it) }
}
