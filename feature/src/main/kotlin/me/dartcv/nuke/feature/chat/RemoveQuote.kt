package me.dartcv.nuke.feature.chat

import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.shown
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.arg

/** The delete key removes the quote above the input field once there is no text left. */
@Feature(id = "chat.remove_quote", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatInputQueries.Editor::class, ChatInputQueries.QuotedId::class, ChatInputQueries.ShowQuote::class])
object RemoveQuote : FeatureEntry {
    /** Whoever holds the key to delete all of the text wants to keep the quote. */
    private const val PAUSE_MS = 400

    override fun FeatureScope.install() = installWith(SystemClock::uptimeMillis) { ui.activity?.window?.decorView }

    /** For tests, which have neither a clock nor windows. */
    internal fun FeatureScope.installWith(now: () -> Long, screen: () -> View?) {
        val editor = queries.method(ChatInputQueries.Editor)
        val quoted = queries.method(ChatInputQueries.QuotedId)
        val showQuote = queries.method(ChatInputQueries.ShowQuote)
        var last = -PAUSE_MS.toLong()
        fun deleted() {
            val pause = now() - last
            last += pause
            if (pause < PAUSE_MS) return
            val bar = screen()?.shown(editor.declaringClass) ?: return
            if (Members.invoke(quoted, bar) == 0L) return
            val field = Members.invoke(editor, bar) ?: return
            if ((Members.call(field, "getText") as CharSequence?).isNullOrEmpty()) Members.invoke(showQuote, bar, false, true)
        }
        // Keyboards do the one or the other, and Android ends up here for every kind of field.
        val number = Int::class.javaPrimitiveType
        before(BaseInputConnection::class.java.getMethod("deleteSurroundingText", number, number)) { if (arg<Int>(0) > 0) deleted() }
        before(BaseInputConnection::class.java.getMethod("sendKeyEvent", KeyEvent::class.java)) {
            val event = arg<KeyEvent>(0)
            if (event.keyCode == KeyEvent.KEYCODE_DEL && event.action == KeyEvent.ACTION_DOWN) deleted()
        }
    }
}
