package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Changes the steps that WeChat reads from the phone, before it shows and sends them. */
@Feature(id = "other.steps", category = Category.OTHER, hotToggle = true)
@Requires(queries = [SystemQueries.TodaySteps::class])
object Steps : FeatureEntry {
    /** The server does not count further. */
    private const val MOST = 98_800

    val percent = intOption(default = 200, range = 100..10_000)
    val atLeast = intOption(default = 0, range = 0..MOST)

    override fun FeatureScope.install() {
        mapResult<Long>(SystemQueries.TodaySteps) { changed(it, config[percent], config[atLeast]) }
    }

    /** Before the first step of the day WeChat has none, a negative number. */
    internal fun changed(steps: Long, percent: Int, atLeast: Int): Long =
        if (steps > MOST) steps else (steps.coerceAtLeast(0) * percent / 100).coerceIn(atLeast.toLong(), MOST.toLong()).let { if (it == 0L) steps else it }
}
