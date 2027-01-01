package me.dartcv.nuke.feature.home

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.util.WeakHashMap

/** Each conversation stands on a card of its own. */
@Feature(id = "home.beautify_list", category = Category.HOME, hotToggle = true)
@Requires(
    queries = [
        ConversationListQueries.MainScreen::class, ConversationListQueries.ClassicView::class, ConversationListQueries.RecyclerView::class,
        ConversationListQueries.EntryId::class, ConversationListQueries.BindRow::class, ConversationListQueries.Reload::class,
    ],
)
object BeautifyList : FeatureEntry {
    val corners = intOption(default = 12, range = 0..32)
    val gap = intOption(default = 4, range = 0..12)
    val unread = boolOption(default = true)
    val lines = boolOption(default = false)

    override fun FeatureScope.install() {
        // What the rows had before. Main thread.
        val changed = WeakHashMap<View, Drawable?>()
        onCloseUi {
            for ((content, before) in changed) {
                content.background = before
                lineOf(content)?.alpha = 1f
            }
        }
        config.onChange { reloadConversations() }
        watchConversations { row ->
            // WeChat colours the row itself; what stands in it has no background.
            val content = (row.view as? ViewGroup)?.getChildAt(0) ?: return@watchConversations
            val card = content.background as? Card ?: Card().also {
                if (content !in changed) changed[content] = content.background
                content.background = it
            }
            val context = content.context
            card.show(context.dp(config[corners].toFloat()), context.dp(config[gap].toFloat()), colorOf(row.conversation))
            lineOf(content)?.alpha = if (config[lines]) 1f else 0f
        }
    }

    private fun lineOf(content: View): View? = content.tree().firstOrNull { it.javaClass == View::class.java && it.layoutParams.height == 1 }

    internal fun FeatureScope.colorOf(conversation: ListedConversation): Int = when {
        config[unread] && conversation.isUnread -> UNREAD
        conversation.isPinned -> PINNED
        else -> OTHER
    }

    /** A rounded rectangle that leaves a gap to each side. Unlike the drawables of Android it does not change the padding of its view. */
    private class Card : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var radius = 0f
        private var gap = 0f

        fun show(radius: Float, gap: Float, color: Int) {
            this.radius = radius
            this.gap = gap
            paint.color = color
            invalidateSelf()
        }

        override fun draw(canvas: Canvas) = bounds.run {
            canvas.drawRoundRect(left + gap, top + gap / 2, right - gap, bottom - gap / 2, radius, radius, paint)
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** They let WeChat's background through, light or dark or a picture. */
    internal const val UNREAD = 0x2407C160
    internal const val PINNED = 0x2E808080
    internal const val OTHER = 0x14808080
}
