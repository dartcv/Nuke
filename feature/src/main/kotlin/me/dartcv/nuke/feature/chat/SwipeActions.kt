package me.dartcv.nuke.feature.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.enumOption
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.shown
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.arg
import java.util.WeakHashMap
import kotlin.math.abs

/** Quotes or copies a message that the user swipes to a side. */
@Feature(id = "chat.swipe_actions", category = Category.CHAT, hotToggle = true)
@Requires(
    queries = [
        ChatScreenQueries.BindRow::class, ChatScreenQueries.RowMessage::class, ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class,
        ChatScreenQueries.ListTouch::class, ChatInputQueries.Quote::class,
    ],
)
object SwipeActions : FeatureEntry {
    enum class Action { NONE, QUOTE, COPY }

    val left = enumOption(default = Action.QUOTE)
    val right = enumOption(default = Action.NONE)

    override fun FeatureScope.install() {
        val messages = WeakHashMap<View, StoredMessage>()
        watchRows { messages[it.view] = it.message }

        fun actionOf(distance: Float, message: StoredMessage): Action =
            config[if (distance < 0) left else right].takeIf { it.fits(message) } ?: Action.NONE

        var swipe: RowSwipe? = null
        before(ChatScreenQueries.ListTouch) {
            val event = arg<MotionEvent>(0)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val row = messages.keys.firstOrNull { it.isUnder(event) }
                    swipe = row?.let { RowSwipe(it, Swipe(it.context.dp(16f), it.context.dp(72f), event.rawX, event.rawY)) }
                }
                MotionEvent.ACTION_MOVE -> swipe?.follow(event) { actionOf(it, messages.getValue(swipe!!.row)) != Action.NONE }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val (row, path) = swipe?.also { it.release() } ?: return@before
                    swipe = null
                    if (path.distance == 0f || event.actionMasked == MotionEvent.ACTION_CANCEL) return@before
                    // What is below the finger would take it for a tap.
                    event.action = MotionEvent.ACTION_CANCEL
                    val message = messages[row] ?: return@before
                    if (path.isEnough) act(actionOf(path.distance, message), message, row)
                }
            }
        }
    }

    private fun FeatureScope.act(action: Action, message: StoredMessage, row: View) = when (action) {
        Action.NONE -> Unit
        Action.QUOTE -> quote(message, row)
        Action.COPY -> row.context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, message.body))
    }

    /** There is nothing to write in while messages are being selected, and in chats that take no answer. */
    private fun FeatureScope.quote(message: StoredMessage, row: View) {
        val quote = queries.method(ChatInputQueries.Quote)
        val bar = row.rootView.shown(quote.declaringClass) ?: return
        Members.invoke(quote, bar, message.message, null)
    }

    internal fun Action.fits(message: StoredMessage): Boolean = when (this) {
        Action.NONE -> false
        Action.COPY -> message.type == StoredMessage.TEXT
        // As in WeChat's menu: not before the server has it, and nothing from a public account.
        Action.QUOTE -> message.serverId != 0L && !message.talker.startsWith("gh_") && (message.isApp || message.type in QUOTABLE)
    }

    private val QUOTABLE = setOf(
        StoredMessage.TEXT, StoredMessage.PICTURE, StoredMessage.VOICE, StoredMessage.CARD, StoredMessage.VIDEO, StoredMessage.STICKER, StoredMessage.LOCATION,
    )

    private fun View.isUnder(event: MotionEvent): Boolean {
        if (!isShown) return false
        val corner = IntArray(2).also(::getLocationOnScreen)
        return event.rawX.toInt() in corner[0]..corner[0] + width && event.rawY.toInt() in corner[1]..corner[1] + height
    }

    private data class RowSwipe(val row: View, val path: Swipe) {
        /** The row goes with the finger if [does] says that there is something to do on that side. */
        fun follow(event: MotionEvent, does: (Float) -> Boolean) {
            val wasEnough = path.isEnough
            path.move(event.rawX, event.rawY)
            if (path.distance == 0f || !does(path.distance)) return
            row.translationX = path.shift
            if (path.isEnough && !wasEnough) row.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }

        fun release() {
            if (row.translationX != 0f) row.animate().translationX(0f).start()
        }
    }
}

/** The way of one finger from where it came down. It is a swipe once it has gone [start] to a side, unless it went up or down first. */
internal class Swipe(private val start: Float, private val enough: Float, private val x: Float, private val y: Float) {
    /** To the right, or to the left if it is negative; 0 as long as it is no swipe. */
    var distance = 0f
        private set
    private var isOther = false

    val isEnough: Boolean get() = abs(distance) >= enough

    /** How far the row goes along. */
    val shift: Float get() = distance.coerceIn(-enough, enough)

    fun move(toX: Float, toY: Float) {
        val sideways = toX - x
        if (distance == 0f) {
            if (isOther || abs(sideways) < start && abs(toY - y) < start) return
            isOther = abs(sideways) < 2 * abs(toY - y)
        }
        if (!isOther) distance = sideways
    }
}
