package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.feature.api.skip
import me.dartcv.nuke.feature.common.without
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** WeChat stores no ads that come with the posts, and shows none of those that it has stored before. */
@Feature(id = "moments.no_ads", category = Category.MOMENTS, hotToggle = true)
@Requires(queries = [MomentsQueries.StoreAds::class, MomentsQueries.TimelinePage::class])
object NoAds : FeatureEntry {
    override fun FeatureScope.install() {
        skip(*queries.methods(MomentsQueries.StoreAds).toTypedArray())
        mapResult<List<*>>(MomentsQueries.TimelinePage) { page -> page.without { it != null && Members.call(it, "isAd") == true } ?: page }
    }
}
