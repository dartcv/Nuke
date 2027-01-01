package me.dartcv.nuke.feature.chat

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.common.AddedViews
import me.dartcv.nuke.feature.common.dp
import me.dartcv.nuke.feature.common.isNight
import me.dartcv.nuke.feature.common.shown
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** A button in chats that goes back to the newest message. */
@Feature(id = "chat.back_to_bottom", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatInputQueries.SetPeer::class, ChatInputQueries.Touched::class, ChatScreenQueries.ListAdapter::class])
object BackToBottom : FeatureEntry {
    /** So many messages below the last one on the screen make the button worth its place. */
    private const val FAR = 8

    internal fun isFar(last: Int, count: Int) = count - 1 - last >= FAR

    override fun FeatureScope.install() {
        val listType = queries.method(ChatScreenQueries.ListAdapter).declaringClass
        val bar = queries.method(ChatInputQueries.SetPeer).declaringClass
        val added = AddedViews(this)
        fun addTo(screen: View) {
            val list = screen.tree().firstOrNull(listType::isInstance) ?: return
            val place = list.parent as? FrameLayout ?: return
            if (place.tree().any { it is BackButton }) return
            val button = BackButton(place.context, list) { place.rootView.shown(bar)?.let { goToNewest(it) } }
            val side = place.context.dp(40f).toInt()
            // Higher than the button with which WeChat leads back to a quote.
            val margins = FrameLayout.LayoutParams(side, side, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, side * 2 / 5, side * 3 / 2) }
            added.add(button.apply { layoutParams = margins }, place)
        }
        after(ChatInputQueries.SetPeer) { (receiver as View).let { addTo(it.rootView) } }
        post { ui.activity?.window?.decorView?.let(::addTo) }
    }

    /** As when the user touches the field of [bar]. */
    internal fun FeatureScope.goToNewest(bar: Any) {
        val touched = queries.method(ChatInputQueries.Touched)
        val listener = touched.declaringClass.interfaces.single()
        Members.invoke(touched, fieldOf(queries.method(ChatInputQueries.SetPeer).declaringClass, listener).get(bar), bar, null)
    }

    /** Shows itself while [list] is far from its end. */
    @SuppressLint("ViewConstructor")
    private class BackButton(context: Context, private val list: View, go: () -> Unit) : View(context), ViewTreeObserver.OnScrollChangedListener {
        private val night = context.isNight
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val arrow = Path()

        init {
            visibility = GONE
            setOnClickListener { go() }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            viewTreeObserver.addOnScrollChangedListener(this)
        }

        override fun onDetachedFromWindow() {
            viewTreeObserver.removeOnScrollChangedListener(this)
            super.onDetachedFromWindow()
        }

        override fun onScrollChanged() {
            val rows = Members.call(list, "getListView") ?: return
            val far = isFar(Members.call(rows, "getLastVisiblePosition") as Int, Members.call(rows, "getCount") as Int)
            visibility = if (far) VISIBLE else GONE
        }

        override fun onDraw(canvas: Canvas) {
            val half = width / 2f
            paint.style = Paint.Style.FILL
            paint.color = if (night) 0xF0323232.toInt() else 0xF0FFFFFF.toInt()
            canvas.drawCircle(half, half, half, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = half / 10
            paint.color = if (night) 0xFFD0D0D0.toInt() else 0xFF505050.toInt()
            arrow.rewind()
            arrow.moveTo(half * 0.65f, half * 0.85f)
            arrow.lineTo(half, half * 1.2f)
            arrow.lineTo(half * 1.35f, half * 0.85f)
            canvas.drawPath(arrow, paint)
        }
    }
}
