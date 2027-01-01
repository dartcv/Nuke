package me.dartcv.nuke.feature.media

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.query.defs.StickerQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** More single stickers than WeChat's 999. What its server keeps of them is up to the server. */
@Feature(id = "media.no_sticker_limit", category = Category.MEDIA, hotToggle = true)
@Requires(queries = [StickerQueries.Limit::class])
object NoStickerLimit : FeatureEntry {
    private const val MANY = 100_000

    override fun FeatureScope.install() {
        mapResult<Int>(StickerQueries.Limit) { maxOf(it, MANY) }
    }
}
