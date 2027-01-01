package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.forceResult
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.annotation.Stage

/**
 * WeChat does not replace its own code by patches from the server. A process of its own unpacks them, so all have the Hook. WeChat
 * loads a patch that is there already before any Hook, and remembers the answer until it restarts.
 */
@Feature(id = "other.block_patches", category = Category.OTHER, stage = Stage.CRITICAL, process = [ProcessKind.MAIN, ProcessKind.OTHER])
@Requires(queries = [SystemQueries.PatchesEnabled::class])
object BlockPatches : FeatureEntry {
    override fun FeatureScope.install() {
        forceResult(SystemQueries.PatchesEnabled, value = false)
    }
}
