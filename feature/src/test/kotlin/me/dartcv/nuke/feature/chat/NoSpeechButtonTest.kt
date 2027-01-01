package me.dartcv.nuke.feature.chat

import android.view.View
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.ChatInputQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoSpeechButtonTest {
    class Button : View(null) {
        var state = VISIBLE
        override fun getVisibility() = state
        override fun setVisibility(visibility: Int) = Unit.also { state = visibility }
    }

    class Bar : View(null) {
        val button = Button()
        fun speech(): View = button
    }

    private val speech = Bar::class.java.getDeclaredMethod("speech")
    private val scope = FakeScope(mapOf(ChatInputQueries.SpeechButton to speech)).also { with(NoSpeechButton) { it.installWith { null } } }

    @Test fun hidesTheButtonUntilTheFeatureEnds() {
        val bar = Bar()
        assertNull(scope.call(speech, receiver = bar) { bar.button })
        assertEquals(View.GONE, bar.button.state)
        assertNull(scope.call(speech, receiver = bar) { bar.button })
        scope.close()
        assertEquals(View.VISIBLE, bar.button.state)
    }
}
