package me.dartcv.nuke.feature.chat

import android.view.View
import android.widget.ImageView
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.ChatScreenQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class NoBackgroundDimTest {
    open class Layer : ImageView(null) {
        var state = VISIBLE
        override fun getVisibility() = state
        override fun setVisibility(visibility: Int) = Unit.also { state = visibility }
    }

    class Picture : Layer()

    @Suppress("unused")
    class Background(private val picture: ImageView?, private val layer: ImageView?) {
        fun show() = Unit
    }

    private val show = Background::class.java.getDeclaredMethod("show")
    private val scope = FakeScope(mapOf(ChatScreenQueries.ShowBackground to show, ChatScreenQueries.Background to Picture::class.java)).install(NoBackgroundDim)

    @Test fun takesTheLayerAwayUntilTheFeatureEnds() {
        val picture = Picture()
        val layer = Layer()
        scope.call(show, receiver = Background(picture, layer))
        assertEquals(View.VISIBLE to View.GONE, picture.state to layer.state)
        scope.close()
        assertEquals(View.VISIBLE, layer.state)
    }

    @Test fun leavesTheLayerOfLightModeAlone() {
        val layer = Layer().apply { state = View.GONE }
        scope.call(show, receiver = Background(null, layer))
        scope.close()
        assertEquals(View.GONE, layer.state)
    }
}
