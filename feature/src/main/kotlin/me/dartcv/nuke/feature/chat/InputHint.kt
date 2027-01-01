package me.dartcv.nuke.feature.chat

import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.shown
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Puts a text of the user's into the empty input field of a chat. */
@Feature(id = "chat.input_hint", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatInputQueries.SetPeer::class, ChatInputQueries.SetHint::class, ChatInputQueries.Editor::class])
object InputHint : FeatureEntry {
    val text = stringOption(maxLength = 60)

    override fun FeatureScope.install() = installWith { ui.activity?.window?.decorView }

    /** For tests, which have no windows. */
    internal fun FeatureScope.installWith(screen: () -> View?) {
        val setHint = queries.method(ChatInputQueries.SetHint)
        val editor = queries.method(ChatInputQueries.Editor)
        var last = ""
        fun put(bar: Any, hint: String) {
            last = hint
            Members.invoke(setHint, bar, hint)
        }
        after(ChatInputQueries.SetPeer) {
            val bar = receiver ?: return@after
            // Some chats have a hint of WeChat's own, such as those with its assistant.
            val current = Members.invoke(editor, bar)?.let { Members.call(it, "getHint") } as CharSequence?
            if (current.isNullOrEmpty() || current.toString() == last) put(bar, config[text])
        }
        fun change(hint: String) = screen()?.shown(setHint.declaringClass)?.let { put(it, hint) }
        post { change(config[text]) }
        config.onChange { change(config[text]) }
        onCloseUi { change("") }
    }
}
