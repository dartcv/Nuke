package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.skip
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Videos in the timeline wait until they are tapped. */
@Feature(id = "moments.no_autoplay", category = Category.MOMENTS, hotToggle = true)
@Requires(queries = [MomentsQueries.AutoPlay::class])
object NoAutoplay : FeatureEntry {
    override fun FeatureScope.install() {
        skip(MomentsQueries.AutoPlay)
    }
}
