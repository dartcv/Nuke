package me.dartcv.nuke.feature.media

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.query.defs.MessageSendQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The length that stands beside the user's voices, for both sides. The voice itself is as long as it was spoken. */
@Feature(id = "media.voice_duration", category = Category.MEDIA, hotToggle = true)
@Requires(queries = [MessageSendQueries.FinishVoice::class])
object VoiceDuration : FeatureEntry {
    val seconds = intOption(default = 1, range = 1..60)

    override fun FeatureScope.install() {
        before(MessageSendQueries.FinishVoice) { args[1] = config[seconds] * 1000 }
    }
}
