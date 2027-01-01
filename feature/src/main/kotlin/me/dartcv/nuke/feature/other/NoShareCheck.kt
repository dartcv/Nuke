package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.forceResult
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Apps that were signed again, such as modified ones, may share to WeChat. */
@Feature(id = "other.no_share_check", category = Category.OTHER, hotToggle = true)
@Requires(queries = [SystemQueries.IsAppGenuine::class])
object NoShareCheck : FeatureEntry {
    override fun FeatureScope.install() {
        forceResult(SystemQueries.IsAppGenuine, value = true)
    }
}
