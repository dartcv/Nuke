package me.dartcv.nuke.feature.media

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.forceResult
import me.dartcv.nuke.query.defs.MediaQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Files that WeChat's server has marked as dangerous open like any other. The mark stays in the message. */
@Feature(id = "media.allow_risky_files", category = Category.MEDIA, hotToggle = true)
@Requires(queries = [MediaQueries.FileRisk::class])
object AllowRiskyFiles : FeatureEntry {
    override fun FeatureScope.install() {
        forceResult(MediaQueries.FileRisk, 0)
    }
}
