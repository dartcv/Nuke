package me.dartcv.nuke.feature.common

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.LinearInterpolator

/** Main thread. Turns all its views by one animation, which runs only while there are any. */
internal class Carousel(private val animator: ValueAnimator) {
    private val views = HashSet<View>()

    init {
        animator.setFloatValues(0f, 360f)
        animator.interpolator = LinearInterpolator()
        animator.repeatCount = ValueAnimator.INFINITE
        animator.addUpdateListener { for (view in views) view.rotation = it.animatedValue as Float }
    }

    /** Also takes effect in the middle of a turn. */
    fun setTurn(ms: Int) {
        animator.duration = ms.toLong()
    }

    fun add(view: View) {
        if (views.add(view) && views.size == 1) animator.start()
    }

    fun remove(view: View) {
        if (!views.remove(view)) return
        if (views.isEmpty()) animator.cancel()
        view.rotation = 0f
    }

    fun clear() = views.toList().forEach(::remove)
}
