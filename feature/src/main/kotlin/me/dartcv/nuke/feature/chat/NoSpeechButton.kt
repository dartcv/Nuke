package me.dartcv.nuke.feature.chat

import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.shown
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.lang.ref.WeakReference

/** Takes away the button in the input field that turns speech into text. */
@Feature(id = "chat.no_speech_button", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatInputQueries.SpeechButton::class])
object NoSpeechButton : FeatureEntry {
    override fun FeatureScope.install() = installWith { ui.activity?.window?.decorView }

    /** For tests, which have no windows. */
    internal fun FeatureScope.installWith(screen: () -> View?) {
        val button = queries.method(ChatInputQueries.SpeechButton)
        var hidden = WeakReference<View>(null)
        mapResult<View?>(ChatInputQueries.SpeechButton) {
            // Shown before the feature began: WeChat does not get to it any more.
            if (it?.visibility == View.VISIBLE) {
                it.visibility = View.GONE
                hidden = WeakReference(it)
            }
            null
        }
        post { screen()?.shown(button.declaringClass)?.let { Members.invoke(button, it) } }
        onCloseUi { hidden.get()?.visibility = View.VISIBLE }
    }
}
