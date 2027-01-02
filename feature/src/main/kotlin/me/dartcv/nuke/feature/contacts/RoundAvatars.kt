package me.dartcv.nuke.feature.contacts

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.intercept
import me.dartcv.nuke.query.defs.AvatarQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The pictures of people and groups are round, or have the corners that the user likes. */
@Feature(id = "contacts.round_avatars", category = Category.CONTACTS, hotToggle = true)
@Requires(queries = [AvatarQueries.Draw::class, AvatarQueries.DrawLoaded::class])
object RoundAvatars : FeatureEntry {
    /** The radius in percent of the side. WeChat's own pictures have 10 already, and what is cut off does not come back. */
    val corners = intOption(default = 50, range = 10..50)

    /** Replaced in tests. */
    internal var cut: (canvas: Canvas, picture: Drawable, corner: Float) -> Unit = ::cutCorners

    override fun FeatureScope.install() {
        val drawAgain = drawAgain()
        config.onChange { drawAgain() }
        // Cuts what is drawn and leaves WeChat's own radius alone: the loader of DrawLoaded reads it later, on another thread,
        // and where there is no picture it starts over for as long as the radius is not the one the drawable was made with.
        intercept(AvatarQueries.Draw, AvatarQueries.DrawLoaded) {
            val canvas = args[0] as Canvas
            val saved = canvas.save()
            try {
                cut(canvas, receiver as Drawable, config[corners] / 100f)
                proceed()
            } finally {
                canvas.restoreToCount(saved)
            }
        }
    }

    private fun cutCorners(canvas: Canvas, picture: Drawable, corner: Float) {
        val area = RectF(picture.bounds)
        canvas.clipPath(Path().apply { addRoundRect(area, corner * area.width(), corner * area.height(), Path.Direction.CW) })
    }
}
