package me.dartcv.nuke.feature.chat

import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.colorOption
import me.dartcv.nuke.feature.api.fileOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.common.NinePatchPicture
import me.dartcv.nuke.feature.common.ViewLook
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.isNight
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.util.WeakHashMap

/** Gives the bubbles of texts, quotes and voice messages colors, round corners or pictures of the user's choice. */
@Feature(id = "chat.custom_bubbles", category = Category.CHAT, hotToggle = true)
@Requires(
    queries = [
        ChatScreenQueries.BindRow::class, ChatScreenQueries.RowMessage::class, ChatScreenQueries.ListAdapter::class,
        ChatScreenQueries.Talker::class, ChatScreenQueries.MessageText::class,
    ],
)
object CustomBubbles : FeatureEntry {
    val own = colorOption()
    val others = colorOption()
    val ownText = colorOption()
    val othersText = colorOption()
    val radius = intOption(default = 16, range = 0..40)
    val ownPicture = fileOption(accept = "image/png", maxBytes = 1 shl 20)
    val othersPicture = fileOption(accept = "image/png", maxBytes = 1 shl 20)
    val dark = boolOption(default = true)

    private val TYPES = setOf(StoredMessage.TEXT, StoredMessage.QUOTE, StoredMessage.VOICE)

    /** How to paint the bubbles of one side; null leaves it to WeChat. */
    internal class Paint(val background: ((View) -> Drawable)?, val text: Int?)

    override fun FeatureScope.install() {
        fun paint(isOwn: Boolean): Paint {
            val picture = config[if (isOwn) ownPicture else othersPicture]?.let(NinePatchPicture::read)
            val color = config[if (isOwn) own else others]
            val round = config[radius].toFloat()
            return Paint(
                background = when {
                    picture != null -> { view -> picture.drawable(view.resources) }
                    color != null -> { view ->
                        GradientDrawable().apply {
                            this.color = ColorStateList.valueOf(color)
                            cornerRadius = view.context.dp(round)
                        }
                    }
                    else -> null
                },
                text = config[if (isOwn) ownText else othersText],
            )
        }
        installWith(::paint) { it.context.isNight }
    }

    /** For tests, which have neither pictures nor a context. */
    internal fun FeatureScope.installWith(paint: (isOwn: Boolean) -> Paint, isNight: (View) -> Boolean) {
        var paints = listOf(false, true).map(paint)
        config.onChange { paints = listOf(false, true).map(paint) }
        val textType = queries.clazz(ChatScreenQueries.MessageText)
        val bubbles = WeakHashMap<View, Bubble>()
        watchRows { row ->
            val view = row.content ?: return@watchRows
            bubbles.remove(view)?.undo(view)
            // What has no background of its own is no bubble.
            if (row.message.type !in TYPES || view.background == null || isNight(view) && !config[dark]) return@watchRows
            val paint = paints[if (row.message.isOwn) 1 else 0]
            bubbles[view] = Bubble(view, paint.background?.invoke(view), paint.text?.takeIf { textType.isInstance(view) })
        }
        onCloseUi { for ((view, bubble) in bubbles) bubble.undo(view) }
    }

    /** What was changed about [view]. WeChat may have set some of it anew since then, which stays. */
    private class Bubble(view: View, private val background: Drawable?, private val text: Int?) {
        private val look = ViewLook(view)
        private val textBefore = text?.let { Members.call(view, "getCurrentTextColor") as Int }

        init {
            if (background != null) view.background = background
            if (text != null) Members.call(view, "setTextColor", text)
        }

        fun undo(view: View) {
            if (background != null && view.background === background) look.restore(view)
            if (text != null && Members.call(view, "getCurrentTextColor") == text) Members.call(view, "setTextColor", textBefore)
        }
    }
}
