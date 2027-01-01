package me.dartcv.nuke.feature.media

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.query.defs.MediaQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Videos that WeChat would send as a file, or not at all, because of their size. Pictures and files have a limit of 1 GB already. */
@Feature(id = "media.no_size_limit", category = Category.MEDIA, hotToggle = true)
@Requires(queries = [MediaQueries.VideoLimit::class])
object NoSizeLimit : FeatureEntry {
    /** WeChat keeps the number in an int here and there. */
    private const val LIMIT = 1L shl 30

    override fun FeatureScope.install() {
        mapResult<Long>(MediaQueries.VideoLimit) { maxOf(it, LIMIT) }
    }
}
