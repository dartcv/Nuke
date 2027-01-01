package me.dartcv.nuke.feature.moments

import android.content.Context
import android.content.Intent
import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.ownerOf
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.host.service.StoredPost
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.util.Collections
import java.util.WeakHashMap

/** A tap on the empty part of a post in the timeline opens its own page. Its text, pictures and buttons keep what they do. */
@Feature(id = "moments.tap_details", category = Category.MOMENTS, hotToggle = true)
@Requires(queries = [MomentsQueries.BindRow::class, MomentsQueries.OfRow::class])
object TapDetails : FeatureEntry {
    override fun FeatureScope.install() {
        val ofRow = queries.method(MomentsQueries.OfRow)
        val rows = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
        after(MomentsQueries.BindRow) {
            val holder = args[1] ?: return@after
            val view = Members.fieldOrNull(holder, "itemView") as View
            if (view !in rows && view.hasOnClickListeners()) return@after
            val post = StoredPost(checkNotNull(Members.invoke(ofRow, ownerOf(checkNotNull(args[2]), ofRow.declaringClass))))
            view.setOnClickListener { it.context.open(post) }
            rows += view
        }
        onCloseUi {
            for (view in rows) {
                view.setOnClickListener(null)
                view.isClickable = false
            }
        }
    }

    private fun Context.open(post: StoredPost) = startActivity(
        Intent().setClassName(packageName, "com.tencent.mm.plugin.sns.ui.SnsCommentDetailUI")
            .putExtra("INTENT_TALKER", post.author).putExtra("INTENT_SNS_LOCAL_ID", Members.call(post.info, "getLocalid") as String),
    )
}
