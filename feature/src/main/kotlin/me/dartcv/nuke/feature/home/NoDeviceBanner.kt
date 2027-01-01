package me.dartcv.nuke.feature.home

import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.query.defs.MainScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** No line above the conversations while WeChat is open on a computer. */
@Feature(id = "home.no_device_banner", category = Category.HOME, hotToggle = true)
@Requires(queries = [MainScreenQueries.SetDeviceBanner::class, MainScreenQueries.UpdateDeviceBanner::class])
object NoDeviceBanner : FeatureEntry {
    override fun FeatureScope.install() {
        before(MainScreenQueries.SetDeviceBanner) { args[0] = View.GONE }
        mapResult<Boolean>(MainScreenQueries.UpdateDeviceBanner) { false }
    }
}
