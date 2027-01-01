package me.dartcv.nuke.feature.media

import android.app.Activity
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.query.defs.MediaQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Chats offer live photos, which WeChat's server has not switched on for everybody. */
@Feature(id = "media.live_photos", category = Category.MEDIA, hotToggle = true)
@Requires(queries = [MediaQueries.OpenPicker::class])
object LivePhotos : FeatureEntry {
    override fun FeatureScope.install() {
        before(MediaQueries.OpenPicker) {
            val intent = (receiver as Activity).intent
            // The name of one of the page's modes: live photos are found, and their motion is sent unless the user says no.
            if (isForChat(intent)) intent.putExtra("local_media_picker_live_photo_mode", "ENABLED_AUTO")
        }
    }
}
