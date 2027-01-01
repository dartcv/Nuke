package me.dartcv.nuke.feature.calls

import android.os.Bundle
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.peerListOption
import me.dartcv.nuke.query.defs.CallQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Calls do not ring. WeChat still shows them, and its other sounds stay. */
@Feature(id = "calls.no_ringtone", category = Category.CALLS, hotToggle = true)
@Requires(queries = [CallQueries.PlayCallSound::class])
object NoRingtone : FeatureEntry {
    val incoming = boolOption(true)

    /** What the user hears until the other side answers. */
    val outgoing = boolOption(false)
    val except = peerListOption()

    override fun FeatureScope.install() {
        before(CallQueries.PlayCallSound) {
            val sound = args[1] as Bundle? ?: return@before
            if (sound.getString("scene") != "start" || sound.getString("username") in config[except]) return@before
            if (config[if (sound.getBoolean("isOutCall")) outgoing else incoming]) returnEarly(false)
        }
    }
}
