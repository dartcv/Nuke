package me.dartcv.nuke.feature.moments

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredPost
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Says more about a post in the line below it, where WeChat only tells how long ago it was. */
@Feature(id = "moments.details", category = Category.MOMENTS, hotToggle = true)
@Requires(queries = [MomentsQueries.OfRow::class, MomentsQueries.TimeText::class])
object Details : FeatureEntry {
    /** What the line shows, in this order; [AGO] is WeChat's own text. */
    enum class Detail { AGO, TIME, AUTHOR, ID }

    val shown = enumSetOption(Detail.AGO, Detail.TIME)

    private val FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    override fun FeatureScope.install() {
        mapResult<String?>(MomentsQueries.TimeText) { ago ->
            val post = StoredPost(checkNotNull(Members.invoke(queries.method(MomentsQueries.OfRow), receiver)))
            line(post, ago, config[shown]).ifEmpty { ago }
        }
    }

    internal fun line(post: StoredPost, ago: String?, shown: Set<Detail>, zone: ZoneId = ZoneId.systemDefault()): String =
        Detail.entries.filter { it in shown }.mapNotNull {
            when (it) {
                Detail.AGO -> ago
                Detail.TIME -> FORMAT.format(Instant.ofEpochSecond(post.createTime).atZone(zone))
                Detail.AUTHOR -> post.author
                Detail.ID -> post.id.takeIf { id -> id != 0L }?.let(java.lang.Long::toUnsignedString)
            }
        }.joinToString(" · ")
}
