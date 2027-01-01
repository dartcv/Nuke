package me.dartcv.nuke.feature.moments

import android.view.View
import android.widget.TextView
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.common.onCloseUi
import me.dartcv.nuke.feature.common.ownerOf
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.util.Collections
import java.util.WeakHashMap

/** The line above the timeline that opens the list of likes and comments stays when there are no new ones. */
@Feature(id = "moments.interaction_entry", category = Category.MOMENTS, hotToggle = true)
@Requires(queries = [MomentsQueries.HideInteractions::class, MomentsQueries.Interactions::class, MomentsQueries.InteractionsText::class])
object InteractionEntry : FeatureEntry {
    override fun FeatureScope.install() {
        val lineOf = queries.method(MomentsQueries.Interactions)
        val textOf = queries.method(MomentsQueries.InteractionsText)
        val kept = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
        after(MomentsQueries.HideInteractions) {
            val header = ownerOf(checkNotNull(receiver), lineOf.declaringClass)
            val line = Members.invoke(lineOf, header) as View
            (Members.invoke(textOf, header) as TextView).text = Strings.get(R.string.moments_interactions)
            line.visibility = View.VISIBLE
            kept += line
        }
        // WeChat shows them again when there is something new.
        onCloseUi { for (line in kept) line.visibility = View.GONE }
    }
}
