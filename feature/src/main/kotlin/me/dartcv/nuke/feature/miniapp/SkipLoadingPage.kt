package me.dartcv.nuke.feature.miniapp

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.skip
import me.dartcv.nuke.query.defs.MiniAppQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires

/** A mini program opens without WeChat's loading page; WeChat starts some without one itself, so it copes with that. */
@Feature(id = "miniapp.skip_splash", category = Category.MINIAPP, hotToggle = true, process = [ProcessKind.MINI_APP])
@Requires(queries = [MiniAppQueries.LoadingPage::class])
object SkipLoadingPage : FeatureEntry {
    override fun FeatureScope.install() {
        skip(MiniAppQueries.LoadingPage)
    }
}
