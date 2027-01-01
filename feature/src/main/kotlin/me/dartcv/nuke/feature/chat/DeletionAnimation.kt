package me.dartcv.nuke.feature.chat

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.query.defs.MessageQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.arg
import java.util.WeakHashMap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random

/** A message that the user deletes turns to dust. */
@Feature(id = "chat.deletion_animation", category = Category.CHAT, hotToggle = true)
@Requires(
    queries = [
        MessageQueries.Delete::class, ChatScreenQueries.BindRow::class, ChatScreenQueries.RowMessage::class,
        ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class,
    ],
)
object DeletionAnimation : FeatureEntry {
    override fun FeatureScope.install() = installWith({ Looper.myLooper() == Looper.getMainLooper() }, ::blowAway)

    /** For tests, which draw nothing. */
    internal fun FeatureScope.installWith(onMain: () -> Boolean, blowAway: (View) -> Unit) {
        val rows = WeakHashMap<View, Pair<Long, String>>()
        watchRows { rows[it.view] = it.message.id to it.message.talker }
        before(MessageQueries.Delete) {
            // The row still shows the message: the list hears of it only after this. What goes in the background is nothing the user watches.
            if (!onMain()) return@before
            val message = arg<Long>(0) to args[1]
            rows.entries.firstOrNull { it.value == message && it.key.isShown }?.let { blowAway(it.key) }
        }
    }

    /** Puts a picture of [row] over the list, which the row itself leaves at once, and lets that fall apart. */
    private fun blowAway(row: View) {
        val list = row.parent as? ViewGroup ?: return
        if (row.width == 0 || row.height == 0 || row.height > list.height * 2) return
        val picture = Bitmap.createBitmap(row.width, row.height, Bitmap.Config.ARGB_8888)
        try {
            row.draw(Canvas(picture))
        } catch (_: IllegalArgumentException) {
            // A picture that is only in the memory of the graphics chip; this message goes as always.
            return
        }
        val dust = Dust(picture).apply { setBounds(row.left, row.top, row.right, row.bottom) }
        list.overlay.add(dust)
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900
            addUpdateListener { dust.progress = it.animatedValue as Float }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = list.overlay.remove(dust)
            })
        }.start()
    }

    /** How far along its way, from 0 to 1, a grain is that started at [x] of the width: the left side goes first. */
    internal fun stage(progress: Float, x: Float): Float = (progress * 2 - x).coerceIn(0f, 1f)

    /** [picture] in grains, which rise to the right and vanish as [progress] goes from 0 to 1. */
    private class Dust(private val picture: Bitmap) : Drawable() {
        private val grain = max(1f, sqrt(picture.width.toFloat() * picture.height / GRAINS))
        private val columns = ceil(picture.width / grain).toInt()
        private val rows = ceil(picture.height / grain).toInt()
        private val ways = FloatArray(columns * rows) { 0.3f + Random.nextFloat() }
        private val paint = Paint()
        private val from = Rect()
        private val to = RectF()

        var progress = 0f
            set(value) {
                field = value
                invalidateSelf()
            }

        override fun draw(canvas: Canvas) {
            canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            for (i in ways.indices) {
                val column = i % columns
                val stage = stage(progress, column.toFloat() / columns)
                if (stage == 1f) continue
                val x = column * grain
                val y = i / columns * grain
                from.set(x.toInt(), y.toInt(), (x + grain).toInt(), (y + grain).toInt())
                to.set(from)
                val way = ways[i] * stage * stage * grain * WAY
                to.offset(way, -way / 2)
                paint.alpha = ((1 - stage) * 255).toInt()
                canvas.drawBitmap(picture, from, to, paint)
            }
            canvas.restore()
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Android no longer asks for it")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private const val GRAINS = 1500

    /** So many times its own size a grain flies. */
    private const val WAY = 12
}
