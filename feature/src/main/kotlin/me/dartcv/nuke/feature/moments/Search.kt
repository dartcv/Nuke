package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * The album of a friend shows all posts that this phone still has, such as those that were only in the timeline or that the friend's
 * album has no more. WeChat shows what is in its list for the album, down to the oldest post that it asked the server for.
 */
@Feature(id = "moments.search", category = Category.MOMENTS, hotToggle = true)
@Requires(queries = [MomentsQueries.ReadAlbum::class, MomentsQueries.AlbumCondition::class])
object Search : FeatureEntry {
    override fun FeatureScope.install() {
        // WeChat counts posts and chooses what to ask the server for by the same condition, which has to stay.
        val reading = ThreadLocal<Unit>()
        before(MomentsQueries.ReadAlbum) {
            val isOwn = args[3] == true
            if (isOwn) return@before
            reading.set(Unit)
            args[4] = ""
        }
        after(MomentsQueries.ReadAlbum) { reading.remove() }
        mapResult<String>(MomentsQueries.AlbumCondition) { if (reading.get() == null) it else it.substringBefore(" AND ") }
    }
}
