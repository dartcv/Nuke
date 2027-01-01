package me.dartcv.nuke.feature.chat

import android.view.MotionEvent
import android.view.View
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.ChatInputQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackToBottomTest {
    interface Listener {
        fun touched(view: View, event: MotionEvent?)
    }

    class Events : Listener {
        val touches = mutableListOf<View>()
        override fun touched(view: View, event: MotionEvent?) = Unit.also { touches += view }
    }

    @Suppress("UNUSED_PARAMETER")
    class Bar(@JvmField val listener: Listener) : View(null) {
        fun setPeer(id: String) = Unit
    }

    @Test fun theButtonIsForThoseWhoAreFarBack() {
        assertTrue(BackToBottom.isFar(last = 11, count = 20))
        assertFalse(BackToBottom.isFar(last = 12, count = 20))
        assertFalse(BackToBottom.isFar(last = -1, count = 0))
    }

    @Test fun goesToTheNewestMessageAsWeChatDoes() {
        val scope = FakeScope(
            mapOf(
                ChatInputQueries.SetPeer to Bar::class.java.getDeclaredMethod("setPeer", String::class.java),
                ChatInputQueries.Touched to Events::class.java.getDeclaredMethod("touched", View::class.java, MotionEvent::class.java),
            ),
        )
        val events = Events()
        val bar = Bar(events)
        with(BackToBottom) { scope.goToNewest(bar) }
        assertEquals(listOf<View>(bar), events.touches)
    }
}
