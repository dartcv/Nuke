package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.query.defs.MomentsActionQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** New posts say that they come from an app of the user's choice. */
@Feature(id = "moments.source_app", category = Category.MOMENTS, hotToggle = true)
@Requires(queries = [MomentsActionQueries.Publish::class, MomentsActionQueries.SetAppId::class, MomentsActionQueries.SetAppName::class])
object SourceApp : FeatureEntry {
    /** As the app has it on WeChat's open platform. Each of the two that is empty stays as WeChat has it. */
    val appId = stringOption(maxLength = 64)
    val name = stringOption(maxLength = 64)

    override fun FeatureScope.install() {
        before(MomentsActionQueries.Publish) {
            config[appId].trim().ifEmpty { null }?.let { Members.invoke(queries.method(MomentsActionQueries.SetAppId), receiver, it) }
            config[name].trim().ifEmpty { null }?.let { Members.invoke(queries.method(MomentsActionQueries.SetAppName), receiver, it) }
        }
    }
}
