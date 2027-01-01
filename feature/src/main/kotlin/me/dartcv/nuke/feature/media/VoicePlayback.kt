package me.dartcv.nuke.feature.media

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.skip
import me.dartcv.nuke.query.defs.MediaQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** A voice goes on through the speaker when something comes near the phone; the screen stays on too. */
@Feature(id = "media.voice_playback", category = Category.MEDIA, hotToggle = true)
@Requires(queries = [MediaQueries.NearTheEar::class])
object VoicePlayback : FeatureEntry {
    override fun FeatureScope.install() {
        skip(MediaQueries.NearTheEar)
    }
}
