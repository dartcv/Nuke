package me.dartcv.nuke.feature.contacts

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.intercept
import me.dartcv.nuke.query.defs.AvatarQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The pictures of people and groups are round, or have the corners that the user likes. */
@Feature(id = "contacts.round_avatars", category = Category.CONTACTS, hotToggle = true)
@Requires(queries = [AvatarQueries.Draw::class])
object RoundAvatars : FeatureEntry {
    /** The radius in percent of the side. */
    val corners = intOption(default = 50, range = 0..50)

    override fun FeatureScope.install() {
        val corner = cornerField()
        val drawAgain = drawAgain()
        config.onChange { drawAgain() }
        // WeChat keeps finished pictures for each radius.
        intercept(AvatarQueries.Draw) {
            val own = corner.getFloat(receiver)
            corner.setFloat(receiver, config[corners] / 100f)
            try {
                proceed()
            } finally {
                corner.setFloat(receiver, own)
            }
        }
    }
}
