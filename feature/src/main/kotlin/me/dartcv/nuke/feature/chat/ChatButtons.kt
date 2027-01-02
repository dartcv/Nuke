package me.dartcv.nuke.feature.chat

import android.app.Activity
import android.view.View
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.runtime.hook.arg
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** A button of the bar below a chat; [id] is its name in WeChat's statistics. WeChat does nothing when one is held. */
internal enum class ChatButton(val id: String) {
    PLUS("chat_plus_btn"), SEND("chat_send_btn"), STICKERS("chat_emoji_button"), VOICE("chat_left_side_audio_btn")
}

private class Held(val scope: FeatureScope, val button: ChatButton, val title: Int, val action: (Activity, Peer) -> Unit)

/** Of all features: a button does one thing at once and asks when there are several. */
private val all = CopyOnWriteArrayList<Held>()

/**
 * Runs [action] when the user holds [button] in a chat with somebody the module can send to. [title] is a string of the module that
 * says what it does. WeChat names the buttons when it makes the bar, which it keeps, so a feature with this cannot start while
 * WeChat runs (hotToggle). Needs NameButton of [ChatInputQueries] and ListAdapter and Talker of ChatScreenQueries.
 */
internal fun FeatureScope.onHold(button: ChatButton, title: Int, action: (Activity, Peer) -> Unit) {
    val held = Held(this, button, title, action)
    all += held
    val views = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    after(ChatInputQueries.NameButton) {
        if (args[1] != button.id) return@after
        val view = arg<View>(0)
        if (views.add(view)) view.setOnLongClickListener { hold(button) }
    }
    onCloseUi { if (all.none { it.button == button }) views.forEach { it.setOnLongClickListener(null) } }
    // Runs before the line above: the last is the first.
    onClose { all -= held }
}

/**
 * [onHold] for what takes the text that the user has written. As soon as there is one, WeChat shows the send button in the place of the
 * plus button, unless the user has its enter key send.
 */
internal fun FeatureScope.onHoldWritten(title: Int, action: (Activity, Peer) -> Unit) {
    onHold(ChatButton.PLUS, title, action)
    onHold(ChatButton.SEND, title, action)
}

private fun hold(button: ChatButton): Boolean {
    val actions = all.filter { it.button == button }
    val first = actions.firstOrNull() ?: return false
    val activity = first.scope.ui.activity ?: return false
    val peer = first.scope.openChat(activity)?.let { Conversations.peerOf(it.peer) } ?: return false
    if (actions.size == 1) return true.also { first.action(activity, peer) }
    first.scope.ui.dialog {
        DialogContent(
            title = Strings.get(R.string.dialog_hold_title),
            items = actions.map { Strings.get(it.title) },
            buttons = listOf(DialogButton(Strings.get(R.string.web_cancel))),
            onItem = { actions[it].action(activity, peer) },
        )
    }
    return true
}
