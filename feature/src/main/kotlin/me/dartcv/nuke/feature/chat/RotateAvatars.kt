package me.dartcv.nuke.feature.chat

import android.animation.ValueAnimator
import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.common.Carousel
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.arg

/** Turns the avatars beside the messages for as long as the user can see them. */
@Feature(id = "chat.rotate_avatars", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatScreenQueries.Avatar::class, ChatScreenQueries.AvatarWindowVisibility::class, ChatScreenQueries.AvatarVisibility::class])
object RotateAvatars : FeatureEntry {
    /** How long one turn takes. */
    val turnMs = intOption(default = 1000, range = 200..60_000)

    override fun FeatureScope.install() = installWith(ValueAnimator(), ui.activity?.window?.decorView)

    /** For tests, which have neither animations nor windows. [screen] is what the user sees already. */
    internal fun FeatureScope.installWith(animator: ValueAnimator, screen: View?) {
        val avatar = queries.clazz(ChatScreenQueries.Avatar)
        val carousel = Carousel(animator)
        fun update(view: Any?, inVisibleWindow: Boolean) {
            // The methods may be inherited ones, which belong to other views as well.
            if (view !is View || !avatar.isInstance(view)) return
            if (inVisibleWindow && view.isShown) carousel.add(view) else carousel.remove(view)
        }
        after(ChatScreenQueries.AvatarWindowVisibility) {
            // While a view leaves its window, only the argument says so.
            update(receiver, arg<Int>(0) == View.VISIBLE)
        }
        after(ChatScreenQueries.AvatarVisibility) { update(receiver, (receiver as View).windowVisibility == View.VISIBLE) }
        onClose(carousel::clear)

        carousel.setTurn(config[turnMs])
        config.onChange { carousel.setTurn(config[turnMs]) }
        // In a chat that is open already nothing changes its visibility.
        if (screen != null) for (view in screen.tree()) update(view, view.windowVisibility == View.VISIBLE)
    }
}
