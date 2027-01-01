package me.dartcv.nuke.feature.media

import android.app.Activity
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.forceResult
import me.dartcv.nuke.query.defs.MediaQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The switch for originals is on when a chat opens the album; the user may still turn it off. WeChat has two albums for that. */
@Feature(id = "media.send_originals", category = Category.MEDIA, hotToggle = true)
@Requires(queries = [MediaQueries.OpenAlbum::class, MediaQueries.StartsWithOriginals::class])
object SendOriginals : FeatureEntry {
    override fun FeatureScope.install() {
        forceResult(MediaQueries.StartsWithOriginals, true)
        before(MediaQueries.OpenAlbum) {
            val intent = (receiver as Activity).intent
            // Other pages open this album too, and not all of them have the switch.
            if (!intent.getStringExtra("GalleryUI_ToUser").isNullOrEmpty()) intent.putExtra("send_raw_img", true)
        }
    }
}
