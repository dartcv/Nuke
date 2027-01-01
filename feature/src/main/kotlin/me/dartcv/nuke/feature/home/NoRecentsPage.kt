package me.dartcv.nuke.feature.home

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.forceResult
import me.dartcv.nuke.query.defs.MainScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Pulling down the conversations does not open the page with the recent mini programs: nobody pulls far enough. */
@Feature(id = "home.no_recents_page", category = Category.HOME, hotToggle = true)
@Requires(queries = [MainScreenQueries.OpenLimit::class])
object NoRecentsPage : FeatureEntry {
    override fun FeatureScope.install() {
        forceResult(MainScreenQueries.OpenLimit, FAR)
    }

    /** More than any screen has, and little enough for WeChat to calculate with. */
    private const val FAR = 1_000_000
}
