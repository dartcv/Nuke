package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.forceResult
import me.dartcv.nuke.query.defs.DeviceQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.annotation.Stage

/**
 * Lets this phone log in as a tablet, beside the phone that uses the account. The login pages offer that on foldables
 * which the server allows, so WeChat takes the phone for a foldable and does not ask the server. It lays out pages by the
 * same answer, some of them only once: a restart puts all of them right.
 *
 * While it starts, WeChat also works out the device type that its requests carry, from this answer and from how the
 * account logged in. Done before the Hooks, that makes an account logged in as a tablet report a phone, so they come as
 * early as those of a feature can. The order is still not certain in the main process: WeChat begins to start in
 * attachBaseContext already, on a thread of its own.
 */
@Feature(id = "other.tablet_mode", category = Category.OTHER, stage = Stage.CRITICAL)
@Requires(queries = [DeviceQueries.IsFoldable::class, DeviceQueries.MayLogInAsTablet::class])
object TabletMode : FeatureEntry {
    override fun FeatureScope.install() {
        forceResult(DeviceQueries.IsFoldable, value = true)
        forceResult(DeviceQueries.MayLogInAsTablet, value = true)
    }
}
