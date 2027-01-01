package me.dartcv.nuke.feature.miniapp

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.forceResult
import me.dartcv.nuke.query.defs.MiniAppQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires

/** The menu of a mini program has the entries that the mini program hides or blocks, and they work. */
@Feature(id = "miniapp.all_menu_items", category = Category.MINIAPP, hotToggle = true, process = [ProcessKind.MINI_APP])
@Requires(queries = [MiniAppQueries.EntryState::class, MiniAppQueries.EntryStates::class])
object AllMenuItems : FeatureEntry {
    override fun FeatureScope.install() {
        val usable = queries.clazz(MiniAppQueries.EntryState).enumConstants.orEmpty().single { (it as Enum<*>).name == "SHOW_CLICKABLE" }
        forceResult(*queries.methods(MiniAppQueries.EntryStates).toTypedArray(), value = usable)
    }
}
