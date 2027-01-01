package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** WeChat does not offer things nobody asked for. */
@Feature(id = "other.no_toasts", category = Category.OTHER, hotToggle = true)
@Requires(queries = [SystemQueries.ShowRecovery::class, SystemQueries.OfferScreenshot::class])
object NoToasts : FeatureEntry {
    enum class Offer { WATCHING, SCREENSHOT }

    val offers = enumSetOption(Offer.WATCHING, Offer.SCREENSHOT)

    override fun FeatureScope.install() {
        before(SystemQueries.ShowRecovery) { if (Offer.WATCHING in config[offers]) returnEarly(null) }
        before(SystemQueries.OfferScreenshot) { if (Offer.SCREENSHOT in config[offers]) returnEarly(false) }
    }
}
