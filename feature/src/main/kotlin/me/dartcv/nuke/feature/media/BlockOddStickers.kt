package me.dartcv.nuke.feature.media

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.query.defs.StickerQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.Outcome

/** A sticker that says it is huge takes more memory than WeChat has, which then closes each time the chat opens. WeChat shows it as a broken one instead. */
@Feature(id = "media.block_odd_stickers", category = Category.MEDIA, hotToggle = true)
@Requires(queries = [StickerQueries.ReadHead::class])
object BlockOddStickers : FeatureEntry {
    /** 16 MB for each picture; ordinary stickers have a hundredth of it. */
    private const val MOST_PIXELS = 4L shl 20

    /** WeChat's own for a head that it cannot read. */
    private const val BROKEN = -903

    override fun FeatureScope.install() {
        after(StickerQueries.ReadHead) {
            val head = args[3] as? IntArray ?: return@after
            if (head.size < 3 || !isOdd(head[1], head[2])) return@after
            // One place goes on in spite of the answer, but not without a size.
            head[1] = 0
            head[2] = 0
            outcome = Outcome.Returned(BROKEN)
        }
    }

    internal fun isOdd(width: Int, height: Int): Boolean = width < 0 || height < 0 || width.toLong() * height > MOST_PIXELS
}
