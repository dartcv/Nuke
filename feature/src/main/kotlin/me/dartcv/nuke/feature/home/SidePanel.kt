package me.dartcv.nuke.feature.home

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.chat.Swipe
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.hostIcon
import me.dartcv.nuke.feature.common.isNight
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ConversationListQueries
import me.dartcv.nuke.query.defs.PageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Optional
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.BeforeFrame
import me.dartcv.nuke.runtime.hook.arg
import java.text.DateFormat
import java.util.Date

/** A swipe to the right on the conversations, where WeChat has no page, opens a panel with the shortcuts. */
@Feature(id = "home.side_panel", category = Category.HOME, hotToggle = true)
@Requires(
    queries = [
        ConversationListQueries.MainScreen::class, ConversationListQueries.OpenChat::class,
        ConversationListQueries.ClassicTouch::class, ConversationListQueries.RecyclerTouch::class,
    ],
)
@Optional(queries = [PageQueries.Scan::class, PageQueries.PayCode::class, PageQueries.Services::class, PageQueries.Moments::class, PageQueries.Favorites::class])
object SidePanel : FeatureEntry {
    override fun FeatureScope.install() {
        val pull = Pull(this)
        before(ConversationListQueries.ClassicTouch) { pull.on(this) }
        before(ConversationListQueries.RecyclerTouch) { pull.on(this) }
        onCloseUi { pull.panel?.dismiss() }
    }

    /** Follows the finger on the list. Main thread. */
    private class Pull(private val scope: FeatureScope) {
        private var swipe: Swipe? = null
        private var isTaken = false
        var panel: Dialog? = null
            private set

        fun on(frame: BeforeFrame) {
            val event = frame.arg<MotionEvent>(0)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isTaken = false
                    val list = frame.receiver as View
                    swipe = Swipe(list.context.dp(16f), list.context.dp(72f), event.rawX, event.rawY)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (isTaken) return frame.returnEarly(true)
                    val path = swipe ?: return
                    path.move(event.rawX, event.rawY)
                    if (path.distance <= 0 || !path.isEnough) return
                    swipe = null
                    isTaken = true
                    // The row under the finger no longer gets its tap or long press.
                    frame.args[0] = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                    panel = scope.panel(scope.ui.activity ?: return)
                }
                else -> {
                    swipe = null
                    if (isTaken) frame.returnEarly(true)
                }
            }
        }
    }

    private fun FeatureScope.panel(activity: Activity): Dialog {
        val dialog = Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar)
        val night = activity.isNight
        val width = activity.dp(WIDTH)
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val side = activity.dp(20f).toInt()
            setPadding(side, activity.dp(64f).toInt(), side, side)
            setBackgroundColor(if (night) 0xFF191919.toInt() else Color.WHITE)
            addView(line(activity, DateFormat.getDateInstance(DateFormat.FULL).format(Date()), 20f, night))
            for (shortcut in shortcuts(setOf(Shortcut.SCAN, Shortcut.PAY, Shortcut.SERVICES, Shortcut.MOMENTS, Shortcut.FAVORITES, Shortcut.CHAT, Shortcut.SETTINGS))) addView(
                line(activity, Strings.get(shortcut.title), 16f, night).apply {
                    val icon = activity.hostIcon(shortcut.icon).takeIf { it != 0 }?.let(activity::getDrawable)?.mutate()
                    val size = activity.dp(24f).toInt()
                    icon?.setBounds(0, 0, size, size)
                    icon?.setTint(currentTextColor)
                    setCompoundDrawablesRelative(icon, null, null, null)
                    compoundDrawablePadding = activity.dp(16f).toInt()
                    setOnClickListener {
                        dialog.dismiss()
                        open(shortcut)
                    }
                },
            )
        }
        dialog.setContentView(content, ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.run {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.4f)
            setGravity(Gravity.LEFT)
            setLayout(width.toInt(), MATCH_PARENT)
        }
        dialog.show()
        content.translationX = -width
        content.animate().translationX(0f).setDuration(200)
        return dialog
    }

    private fun line(activity: Activity, text: String, size: Float, night: Boolean) = TextView(activity).apply {
        this.text = text
        textSize = size
        gravity = Gravity.CENTER_VERTICAL
        setTextColor(if (night) 0xFFD5D5D5.toInt() else 0xFF191919.toInt())
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, activity.dp(56f).toInt())
    }

    private const val WIDTH = 280f
}
