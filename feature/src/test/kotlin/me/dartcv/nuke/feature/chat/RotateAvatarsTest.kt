package me.dartcv.nuke.feature.chat

import android.animation.ValueAnimator
import android.view.View
import android.view.ViewGroup
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.ChatScreenQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class RotateAvatarsTest {
    /** Has the state that Android keeps; the Hooks are called by hand. */
    private open class Seen : View(null) {
        var inWindow = GONE
        var shown = true
        var angle = 0f
        public override fun onWindowVisibilityChanged(visibility: Int) = Unit
        public override fun onVisibilityChanged(changedView: View, visibility: Int) = Unit
        override fun getWindowVisibility() = inWindow
        override fun isShown() = shown
        override fun setRotation(rotation: Float) = Unit.also { angle = rotation }
    }

    private class Avatar : Seen()

    private class Row(private vararg val views: View) : ViewGroup(null) {
        override fun getChildCount() = views.size
        override fun getChildAt(index: Int) = views[index]
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = Unit
    }

    private class Turning : ValueAnimator() {
        var runs = false
        var starts = 0
        var ms = 0L
        private var angle = 0f
        private var listener: AnimatorUpdateListener? = null
        override fun start() = Unit.also { runs = true; starts++ }
        override fun cancel() = Unit.also { runs = false }
        override fun setDuration(duration: Long) = apply { ms = duration }
        override fun addUpdateListener(listener: AnimatorUpdateListener) = Unit.also { this.listener = listener }
        override fun getAnimatedValue(): Any = angle
        fun turnTo(degrees: Float) {
            check(runs)
            angle = degrees
            listener!!.onAnimationUpdate(this)
        }
    }

    // Declared by a superclass that other views have as well.
    private val window = Seen::class.java.getDeclaredMethod("onWindowVisibilityChanged", Int::class.javaPrimitiveType)
    private val visibility = Seen::class.java.getDeclaredMethod("onVisibilityChanged", View::class.java, Int::class.javaPrimitiveType)
    private val turning = Turning()
    private val scope = FakeScope(
        mapOf(
            ChatScreenQueries.Avatar to Avatar::class.java,
            ChatScreenQueries.AvatarWindowVisibility to window,
            ChatScreenQueries.AvatarVisibility to visibility,
        ),
    )

    private fun install(screen: View? = null) = with(RotateAvatars) { scope.installWith(turning, screen) }

    /** As Android does it: a view that leaves its window hears of it before the window is gone. */
    private fun move(view: Seen, state: Int) {
        if (state == View.VISIBLE) view.inWindow = state
        scope.call(window, state, receiver = view)
        view.inWindow = state
    }

    private fun show(view: Seen, shown: Boolean) {
        view.shown = shown
        scope.call(visibility, view, if (shown) View.VISIBLE else View.GONE, receiver = view)
    }

    @Test fun avatarsTurnTogetherWhileTheyAreSeen() {
        install()
        val (first, second) = List(2) { Avatar() }
        move(first, View.VISIBLE)
        turning.turnTo(90f)
        move(second, View.VISIBLE)
        turning.turnTo(120f)
        assertEquals(listOf(120f, 120f, 1), listOf(first.angle, second.angle, turning.starts))
        move(first, View.GONE)
        assertEquals("upright again", 0f, first.angle)
        turning.turnTo(150f)
        assertEquals(listOf(0f, 150f), listOf(first.angle, second.angle))
        move(second, View.INVISIBLE)
        assertEquals("nobody sees any", listOf(0f, false), listOf(second.angle, turning.runs))
        move(second, View.VISIBLE)
        assertEquals(true, turning.runs)
    }

    @Test fun aHiddenAvatarRests() {
        install()
        val view = Avatar().apply { shown = false }
        move(view, View.VISIBLE)
        assertEquals(false, turning.runs)
        show(view, true)
        assertEquals(true, turning.runs)
        show(view, false)
        assertEquals(false, turning.runs)
        view.inWindow = View.GONE
        show(view, true)
        assertEquals("its window is not seen", false, turning.runs)
    }

    @Test fun otherViewsWithTheSameMethodsRest() {
        install()
        move(Seen(), View.VISIBLE)
        show(Seen().apply { inWindow = View.VISIBLE }, true)
        assertEquals(false, turning.runs)
    }

    @Test fun theTimeOfATurnCanBeChanged() {
        scope.values[RotateAvatars.turnMs] = 3000
        install()
        assertEquals(3000L, turning.ms)
        scope.change(RotateAvatars.turnMs, 500)
        assertEquals(500L, turning.ms)
    }

    @Test fun anOpenChatIsReachedAndLeftAsItWas() {
        val views = List(3) { Avatar() }
        views.take(2).forEach { it.inWindow = View.VISIBLE }
        val other = Seen().apply { inWindow = View.VISIBLE }
        install(Row(views[0], Row(other, views[1]), views[2]))
        turning.turnTo(45f)
        assertEquals(listOf(45f, 45f, 0f, 0f), (views + other).map { it.angle })
        scope.close()
        assertEquals(listOf(0f, 0f), views.take(2).map { it.angle })
        assertEquals(false, turning.runs)
    }
}
