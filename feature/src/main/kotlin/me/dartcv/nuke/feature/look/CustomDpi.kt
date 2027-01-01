package me.dartcv.nuke.feature.look

import android.util.DisplayMetrics
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.query.defs.LookQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Lets WeChat believe in a screen with more or fewer dots per inch. A page that is open keeps its sizes. */
@Feature(id = "look.custom_dpi", category = Category.LOOK)
@Requires(queries = [LookQueries.ScreenMetrics::class])
object CustomDpi : FeatureEntry {
    /** 0 leaves it to WeChat. */
    val dpi = intOption(default = 0, range = 0..1000)

    /** Below this WeChat shows nothing of use, not even its settings. */
    private const val MIN = 170

    override fun FeatureScope.install() {
        mapResult<DisplayMetrics>(LookQueries.ScreenMetrics) { metrics ->
            val chosen = config[dpi]
            if (chosen > 0) changed(metrics, chosen.coerceAtLeast(MIN)) else metrics
        }
    }

    /** A copy: some of these belong to the system. */
    @Suppress("DEPRECATION") // The size of the user's texts is a factor between the two densities.
    internal fun changed(metrics: DisplayMetrics, dpi: Int): DisplayMetrics = DisplayMetrics().apply {
        setTo(metrics)
        val textSize = metrics.scaledDensity / metrics.density
        densityDpi = dpi
        density = dpi.toFloat() / DisplayMetrics.DENSITY_DEFAULT
        scaledDensity = density * textSize
    }
}
