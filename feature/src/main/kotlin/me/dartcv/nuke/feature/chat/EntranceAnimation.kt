package me.dartcv.nuke.feature.chat

import android.view.View
import android.view.animation.Animation
import android.view.animation.Animation.ABSOLUTE
import android.view.animation.Animation.RELATIVE_TO_SELF
import android.view.animation.BounceInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.ScaleAnimation
import android.view.animation.TranslateAnimation
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.enumOption
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.util.WeakHashMap

/** New messages in a chat come in with a movement. */
@Feature(id = "chat.entrance_animation", category = Category.CHAT, hotToggle = true)
@Requires(
    queries = [
        ChatScreenQueries.BindRow::class, ChatScreenQueries.RowMessage::class, ChatScreenQueries.RowAdapter::class,
        ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class, ChatInputQueries.SetPeer::class,
    ],
)
object EntranceAnimation : FeatureEntry {
    enum class Style { BOUNCE, SLIDE, DROP }

    val style = enumOption(default = Style.BOUNCE)

    /** Also the messages that are there when the user opens the chat. */
    val history = boolOption()

    override fun FeatureScope.install() {
        val adapter = queries.field(ChatScreenQueries.RowAdapter)
        val entrances = Entrances()
        val rows = WeakHashMap<View, Long>()
        after(ChatInputQueries.SetPeer) { entrances.opened() }
        watchRows { row ->
            val id = row.message.id
            // WeChat fills the row of a message again when it was sent, which must not stop the movement.
            if (rows.put(row.view, id) != id) row.view.clearAnimation()
            if (entrances.enters(id, row.lastMessage(adapter).id, config[history])) row.view.startAnimation(movement(config[style], row.message.isOwn))
        }
        onCloseUi { for (view in rows.keys) view.clearAnimation() }
    }

    /** An animation that leaves the view's own properties alone: the list moves its rows with those. */
    private fun movement(style: Style, isOwn: Boolean): Animation = when (style) {
        Style.BOUNCE -> ScaleAnimation(0.6f, 1f, 0.6f, 1f, RELATIVE_TO_SELF, if (isOwn) 1f else 0f, RELATIVE_TO_SELF, 1f).apply {
            duration = 350
            interpolator = OvershootInterpolator()
        }
        Style.SLIDE -> TranslateAnimation(RELATIVE_TO_SELF, if (isOwn) 1f else -1f, ABSOLUTE, 0f, ABSOLUTE, 0f, ABSOLUTE, 0f).apply {
            duration = 300
            interpolator = DecelerateInterpolator()
        }
        Style.DROP -> TranslateAnimation(ABSOLUTE, 0f, ABSOLUTE, 0f, RELATIVE_TO_SELF, -2f, ABSOLUTE, 0f).apply {
            duration = 600
            interpolator = BounceInterpolator()
        }
    }
}

/** Tells which messages come into the open chat; each does so once. */
internal class Entrances {
    private val seen = HashSet<Long>()
    private var newestBefore: Long? = null

    fun opened() {
        seen.clear()
        newestBefore = null
    }

    /** [newest] is the last message in the chat at this moment; ids only grow. */
    fun enters(id: Long, newest: Long, history: Boolean): Boolean {
        val before = newestBefore ?: newest.also { newestBefore = it }
        return seen.add(id) && (history || id > before)
    }
}
