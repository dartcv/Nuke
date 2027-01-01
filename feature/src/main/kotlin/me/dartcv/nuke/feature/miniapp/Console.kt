package me.dartcv.nuke.feature.miniapp

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.forceResult
import me.dartcv.nuke.query.defs.MiniAppQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires

/** Every mini program starts with WeChat's own vConsole, which a mini program can otherwise only switch on for itself. */
@Feature(id = "miniapp.console", category = Category.MINIAPP, hotToggle = true, process = [ProcessKind.MAIN, ProcessKind.MINI_APP])
@Requires(queries = [MiniAppQueries.ConsoleShown::class])
object Console : FeatureEntry {
    override fun FeatureScope.install() {
        forceResult(MiniAppQueries.ConsoleShown, value = true)
    }
}
