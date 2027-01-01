package me.dartcv.nuke.feature.look

import android.animation.ValueAnimator
import android.widget.ImageView
import me.dartcv.nuke.feature.FakeScope
import org.junit.Assert.assertEquals
import org.junit.Test

class RotateImagesTest {
    private class Image : ImageView(null) {
        var angle = 0f
        override fun setRotation(rotation: Float) = Unit.also { angle = rotation }
    }

    private class Turning : ValueAnimator() {
        var runs = false
        private var listener: AnimatorUpdateListener? = null
        override fun start() = Unit.also { runs = true }
        override fun cancel() = Unit.also { runs = false }
        override fun setDuration(duration: Long) = this
        override fun addUpdateListener(listener: AnimatorUpdateListener) = Unit.also { this.listener = listener }
        override fun getAnimatedValue(): Any = 90f
        fun turn() = listener!!.onAnimationUpdate(this)
    }

    private val visible = ImageView::class.java.getMethod("onVisibilityAggregated", Boolean::class.javaPrimitiveType)
    private val turning = Turning()
    private val scope = FakeScope(emptyMap()).also { scope -> with(RotateImages) { scope.installWith(turning, null) } }

    @Test fun imagesTurnWhileTheyAreSeen() {
        val (gone, seen) = Image() to Image()
        for (image in listOf(gone, seen)) scope.call(visible, true, receiver = image)
        turning.turn()
        scope.call(visible, false, receiver = gone)
        assertEquals(listOf(0f, 90f, true), listOf(gone.angle, seen.angle, turning.runs))
        scope.close()
        assertEquals("upright again", listOf(0f, false), listOf(seen.angle, turning.runs))
    }
}
