package me.dartcv.nuke.feature.media

import android.app.Activity
import android.content.Intent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.query.defs.MediaQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** More than nine pictures and videos at once for a chat. Each of them is a message of its own, so nothing else counts them. */
@Feature(id = "media.no_count_limit", category = Category.MEDIA, hotToggle = true)
@Requires(queries = [MediaQueries.OpenAlbum::class, MediaQueries.OpenPicker::class])
object NoCountLimit : FeatureEntry {
    /** WeChat keeps a list of this size for the page. */
    private const val MOST = 99

    override fun FeatureScope.install() {
        before(MediaQueries.OpenPicker) {
            val intent = (receiver as Activity).intent
            if (isForChat(intent)) intent.raise("local_media_picker_max_select_count")
        }
        before(MediaQueries.OpenAlbum) {
            val intent = (receiver as Activity).intent
            if (!intent.getStringExtra("GalleryUI_ToUser").isNullOrEmpty()) intent.raise("max_select_count")
        }
    }

    /** Where only one may be chosen, WeChat has a reason for it. */
    private fun Intent.raise(count: String) {
        if (getIntExtra(count, 0) in 2 until MOST) putExtra(count, MOST)
    }
}

/** Whether WeChat opens its page to choose media for a chat; other parts of it use the page too. */
internal fun isForChat(picker: Intent): Boolean =
    picker.getStringExtra("local_media_picker_feature_provider").orEmpty().endsWith(".ChattingLocalMediaPickerFeatureProvider")
