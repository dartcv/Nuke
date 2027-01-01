package me.dartcv.nuke.feature.home

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.model.Conversation
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spec.conversation.DeleteHistory
import me.dartcv.nuke.capability.spec.conversation.HideConversation
import me.dartcv.nuke.capability.spec.conversation.ListConversations
import me.dartcv.nuke.capability.spec.conversation.MarkRead
import me.dartcv.nuke.capability.spec.conversation.MuteConversation
import me.dartcv.nuke.capability.spec.conversation.PinConversation
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.chat.Swipe
import me.dartcv.nuke.feature.common.confirm
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.BeforeFrame
import me.dartcv.nuke.runtime.hook.arg
import java.util.WeakHashMap

/** A swipe to the left on a conversation uncovers buttons. They are only drawn, so that nothing is added to WeChat's rows. */
@Feature(id = "home.swipe_menu", category = Category.HOME, hotToggle = true)
@Requires(
    queries = [
        ConversationListQueries.MainScreen::class, ConversationListQueries.ClassicView::class, ConversationListQueries.RecyclerView::class,
        ConversationListQueries.ClassicTouch::class, ConversationListQueries.RecyclerTouch::class,
        ConversationListQueries.EntryId::class, ConversationListQueries.BindRow::class, ConversationListQueries.Reload::class,
    ],
    capabilities = [ListConversations::class, MarkRead::class, MuteConversation::class, PinConversation::class, HideConversation::class, DeleteHistory::class],
)
object SwipeMenu : FeatureEntry {
    enum class Button(val color: Int) { PIN(0xFF576B95.toInt()), MUTE(0xFF888888.toInt()), READ(0xFF10AEFF.toInt()), HIDE(0xFFFA9D3B.toInt()), DELETE(0xFFFA5151.toInt()) }

    val buttons = enumSetOption(Button.HIDE, Button.DELETE)

    override fun FeatureScope.install() {
        val touch = MenuTouch(this)
        watchConversations(touch::bound)
        before(ConversationListQueries.ClassicTouch) { touch.on(this) }
        before(ConversationListQueries.RecyclerTouch) { touch.on(this) }
        onCloseUi(touch::close)
    }

    /** What [button] does to a conversation whose present state is [now]. */
    internal fun FeatureScope.act(button: Button, now: Conversation) = when (button) {
        Button.PIN -> change(PinConversation, PinConversation.Request(now.peer, !now.isPinned))
        Button.MUTE -> change(MuteConversation, MuteConversation.Request(now.peer, !now.isMuted))
        Button.READ -> change(MarkRead, MarkRead.Request(now.peer))
        Button.HIDE -> change(HideConversation, HideConversation.Request(now.peer))
        Button.DELETE -> confirm(Strings.get(R.string.home_delete_history_question), Strings.get(R.string.home_delete_history_text, now.name)) {
            change(DeleteHistory, DeleteHistory.Request(now.peer))
        }
    }

    private fun <Q : Any> FeatureScope.change(capability: Capability<Q, *>, request: Q) = caps.newCall(capability, request).enqueue {
        if (it is CapResult.Err) ui.toast(R.string.notice_conversation_failed)
    }

    internal fun labelOf(button: Button, now: Conversation?): Int = when (button) {
        Button.PIN -> if (now?.isPinned == true) R.string.home_unpin else R.string.option_home_swipe_menu_buttons_pin
        Button.MUTE -> if (now?.isMuted == true) R.string.home_unmute else R.string.option_home_swipe_menu_buttons_mute
        Button.READ -> R.string.option_home_swipe_menu_buttons_read
        Button.HIDE -> R.string.option_home_swipe_menu_buttons_hide
        Button.DELETE -> R.string.option_home_swipe_menu_buttons_delete
    }

    /** Which of [count] buttons, drawn up to [right] with this [width] each, is at [x]; negative when none is. */
    internal fun placeAt(x: Float, right: Int, width: Float, count: Int): Int = if (x >= right) -1 else (count - 1 - ((right - x) / width).toInt()).coerceAtLeast(-1)

    /** Main thread. Follows the finger over the list. */
    private class MenuTouch(private val scope: FeatureScope) {
        private val ids = WeakHashMap<View, String>()
        private var swipe: Pair<View, Swipe>? = null
        private var menu: Menu? = null

        /** What was touched in the open menu. Nothing else gets this gesture. */
        private var pressed: Pair<Menu, Int>? = null

        fun bound(row: ConversationRow) {
            if (ids.put(row.view, row.id) != row.id && menu?.row === row.view) close()
        }

        fun on(frame: BeforeFrame) {
            val list = frame.receiver as ViewGroup
            val event = frame.arg<MotionEvent>(0)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    swipe = null
                    pressed = menu?.let { it to it.placeAt(event) }
                    if (pressed != null) return frame.returnEarly(true)
                    val row = ids.keys.firstOrNull { it.parent === list && event.y.toInt() in it.top until it.bottom } ?: return
                    if (Conversations.peerOf(ids.getValue(row)) == null || scope.config[buttons].isEmpty()) return
                    swipe = row to Swipe(row.context.dp(16f), row.context.dp(40f), event.rawX, event.rawY)
                    // The pages of the main screen would take the swipe to go to the next one.
                    list.parent?.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (pressed != null) return frame.returnEarly(true)
                    val (row, path) = swipe ?: return
                    path.move(event.rawX, event.rawY)
                    if (path.distance > 0 && menu == null) {
                        swipe = null
                        list.parent?.requestDisallowInterceptTouchEvent(false)
                    } else if (path.distance != 0f) {
                        val isNew = menu == null
                        (menu ?: open(list, row)).pull(path.distance)
                        // The row no longer gets its tap or long press.
                        if (isNew) frame.args[0] = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL } else frame.returnEarly(true)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val touched = pressed
                    val path = swipe?.second
                    pressed = null
                    swipe = null
                    if (touched != null) {
                        val (menu, place) = touched
                        if (event.actionMasked == MotionEvent.ACTION_UP && place == menu.placeAt(event)) menu.tap(place)
                        close()
                    } else if (menu != null) {
                        if (path?.isEnough == true && path.distance < 0) menu?.settle() else close()
                    } else {
                        return
                    }
                    frame.returnEarly(true)
                }
            }
        }

        private fun open(list: ViewGroup, row: View): Menu {
            val opened = Menu(scope, list, row, scope.config[buttons].sorted())
            menu = opened
            val peer = Conversations.peerOf(ids.getValue(row))
            scope.caps.newCall(ListConversations, ListConversations.Request(peer)).enqueue { result ->
                val now = (result as? CapResult.Ok)?.value?.conversations?.singleOrNull()
                scope.post { opened.now = now }
            }
            return opened
        }

        fun close() {
            menu?.close()
            menu = null
        }
    }

    private class Menu(private val scope: FeatureScope, private val list: ViewGroup, val row: View, private val buttons: List<Button>) : Drawable() {
        /** Null until it is known; the buttons do nothing before that. */
        var now: Conversation? = null
            set(value) {
                field = value
                invalidateSelf()
            }
        private val buttonWidth = row.context.dp(76f)
        private val width = buttonWidth * buttons.size
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = row.context.dp(14f)
        }

        init {
            setBounds(0, 0, list.width, list.height)
            list.overlay.add(this)
        }

        fun pull(distance: Float) {
            row.translationX = distance.coerceIn(-width, 0f)
            invalidateSelf()
        }

        fun settle() = slideTo(-width) {}

        fun close() = slideTo(0f) { list.overlay.remove(this) }

        private fun slideTo(x: Float, end: () -> Unit) {
            row.animate().translationX(x).setDuration(160).setUpdateListener { invalidateSelf() }.withEndAction(end).start()
        }

        fun placeAt(event: MotionEvent): Int =
            if (event.y.toInt() in row.top until row.bottom) placeAt(event.x, row.right, buttonWidth, buttons.size) else -1

        fun tap(place: Int) {
            val button = buttons.getOrNull(place) ?: return
            now?.let { with(scope) { act(button, it) } }
        }

        override fun draw(canvas: Canvas) {
            // WeChat has taken the row away.
            if (row.parent !== list) return
            val each = -row.translationX / buttons.size
            val top = row.top.toFloat()
            val bottom = row.bottom.toFloat()
            buttons.forEachIndexed { index, button ->
                val right = row.right - each * (buttons.size - 1 - index)
                canvas.save()
                canvas.clipRect(right - each, top, right, bottom)
                canvas.drawColor(button.color)
                paint.color = TEXT
                canvas.drawText(Strings.get(labelOf(button, now)), right - each / 2, (top + bottom - paint.ascent() - paint.descent()) / 2, paint)
                canvas.restore()
            }
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit

        @Deprecated("Android still asks older drawables", ReplaceWith("PixelFormat.TRANSLUCENT"))
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private const val TEXT = -1
}
