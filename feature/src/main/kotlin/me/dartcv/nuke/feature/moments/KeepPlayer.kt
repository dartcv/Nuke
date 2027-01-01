package me.dartcv.nuke.feature.moments

import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.ownerOf
import me.dartcv.nuke.query.defs.MomentsPlayerQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** A tap on a video hides or shows the buttons of the player instead of closing it. Going back and dragging it down still close it. */
@Feature(id = "moments.keep_player", category = Category.MOMENTS, hotToggle = true)
@Requires(queries = [MomentsPlayerQueries.Tap::class, MomentsPlayerQueries.PageTap::class, MomentsPlayerQueries.Controls::class])
object KeepPlayer : FeatureEntry {
    override fun FeatureScope.install() {
        val controls = queries.field(MomentsPlayerQueries.Controls)
        before(MomentsPlayerQueries.Tap) {
            val view = controls.get(ownerOf(checkNotNull(receiver), controls.declaringClass)) as View?
            view?.visibility = if (view?.visibility == View.VISIBLE) View.INVISIBLE else View.VISIBLE
            returnEarly(true)
        }
        // Its buttons are always there.
        before(MomentsPlayerQueries.PageTap) { returnEarly(true) }
    }
}
