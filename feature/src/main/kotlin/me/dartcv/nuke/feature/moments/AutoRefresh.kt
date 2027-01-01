package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.capability.spec.moments.RefreshPosts
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.common.MINUTE_MS
import me.dartcv.nuke.feature.common.repeatedly
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.annotation.Stage
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/** Loads new posts from time to time while WeChat runs, so that they are there when Moments is opened and other features see them. */
@Feature(id = "moments.auto_refresh", category = Category.MOMENTS, stage = Stage.DEFERRED, hotToggle = true)
@Requires(capabilities = [RefreshPosts::class])
object AutoRefresh : FeatureEntry {
    /** In minutes. */
    val every = intOption(default = 30, range = 10..1_440)

    private const val TIMELINE = "com.tencent.mm.plugin.sns.ui.improve.ImproveSnsTimelineUI"

    override fun FeatureScope.install() = install(System::currentTimeMillis)

    internal fun FeatureScope.install(now: () -> Long) {
        val last = AtomicLong(now())
        // Not to the second, which no person would do.
        val late = AtomicLong(0)
        repeatedly(MINUTE_MS) {
            // The list must not move under the user's finger.
            if (now() - last.get() >= config[every] * MINUTE_MS + late.get() && ui.activity?.javaClass?.name != TIMELINE) {
                last.set(now())
                late.set(Random.nextLong(MINUTE_MS * 3))
                caps.newCall(RefreshPosts, Unit).execute()
            }
            MINUTE_MS
        }
    }
}
