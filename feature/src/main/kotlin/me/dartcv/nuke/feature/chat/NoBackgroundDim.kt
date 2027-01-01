package me.dartcv.nuke.feature.chat

import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.shown
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.util.WeakHashMap

/** The picture behind a chat is as bright in dark mode as in light mode. */
@Feature(id = "chat.no_background_dim", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatScreenQueries.ShowBackground::class, ChatScreenQueries.Background::class])
object NoBackgroundDim : FeatureEntry {
    override fun FeatureScope.install() {
        val picture = queries.clazz(ChatScreenQueries.Background)
        val show = queries.method(ChatScreenQueries.ShowBackground)
        val views = show.declaringClass.declaredFields.filter { it.type == ImageView::class.java }.onEach { it.isAccessible = true }
        val hidden = WeakHashMap<View, Unit>()
        fun hide(layer: View) {
            if (layer.visibility != View.VISIBLE) return Unit.also { hidden.remove(layer) }
            layer.visibility = View.GONE
            hidden[layer] = Unit
        }
        // Both are null until a chat has a picture.
        after(ChatScreenQueries.ShowBackground) { views.mapNotNull { it.get(receiver) as View? }.filterNot(picture::isInstance).forEach(::hide) }
        post {
            val shown = ui.activity?.window?.decorView?.shown(picture) ?: return@post
            (shown.parent as ViewGroup).run { getChildAt(indexOfChild(shown) + 1) }?.let(::hide)
        }
        onCloseUi { for (layer in hidden.keys) layer.visibility = View.VISIBLE }
    }
}
