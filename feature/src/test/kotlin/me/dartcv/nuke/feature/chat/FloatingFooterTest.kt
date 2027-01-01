package me.dartcv.nuke.feature.chat

import android.view.View
import android.widget.LinearLayout
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class FloatingFooterTest {
    private class Line(private val direction: Int) : LinearLayout(null) {
        override fun getOrientation() = direction
    }

    @Test fun theCardIsTheOutermostLineAroundTheField() {
        val inner = Line(LinearLayout.HORIZONTAL)
        val outer = Line(LinearLayout.HORIZONTAL)
        assertSame(outer, FloatingFooter.lineOf(listOf(View(null), inner, outer, Line(LinearLayout.VERTICAL), View(null))))
        assertNull(FloatingFooter.lineOf(listOf(View(null), Line(LinearLayout.VERTICAL))))
    }
}
