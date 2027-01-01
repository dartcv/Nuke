package me.dartcv.nuke.feature.media

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.query.defs.MediaQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** "Send as a group" is on from when WeChat first offers it for the chosen pictures; the user may still turn it off. */
@Feature(id = "media.send_as_group", category = Category.MEDIA, hotToggle = true)
@Requires(queries = [MediaQueries.ChangePicker::class])
object SendAsGroup : FeatureEntry {
    override fun FeatureScope.install() {
        before(MediaQueries.ChangePicker) {
            val staying = args[STAYING] as Int
            val isOffered = args[OFFERED] == true && staying and (1 shl OFFERED - 1) == 0
            // The names of its fields are not kept, but its text has them.
            if (!isOffered || "mediaGroupVisible=true" in args[0].toString()) return@before
            args[ON] = true
            args[STAYING] = staying and (1 shl ON - 1).inv()
        }
    }

    // The places of the arguments; the bits do not count the first.
    private const val OFFERED = 5
    private const val ON = 6
    private const val STAYING = 12
}
