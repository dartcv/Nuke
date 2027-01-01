package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Keeps WeChat from folding the posts of people who sell things into one line. The servers decide which ones those are, and every
 * request for posts tells them whether to do so, by a flag of WeChat's own.
 */
@Feature(id = "moments.no_folding", category = Category.MOMENTS, hotToggle = true)
@Requires(queries = [SystemQueries.FlagValue::class])
object NoFolding : FeatureEntry {
    private const val UNFOLD = "clicfg_sns_ws_un_fold_total_switch"

    override fun FeatureScope.install() {
        before(SystemQueries.FlagValue) { if (args[0] == UNFOLD) returnEarly("1") }
    }
}
