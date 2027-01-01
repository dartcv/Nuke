package me.dartcv.nuke.feature.message

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.query.defs.MessageLimitQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.util.concurrent.CopyOnWriteArraySet

/**
 * More than a hundred messages can be selected. WeChat asks its set of them for the size before it adds one, so the set answers that
 * question, and no other, with less than the limit.
 */
@Feature(id = "message.no_select_limit", category = Category.MESSAGE, hotToggle = true)
@Requires(queries = [MessageLimitQueries.Toggle::class, MessageLimitQueries.Selected::class, MessageLimitQueries.SelectUpTo::class])
object NoSelectLimit : FeatureEntry {
    private const val LIMIT = 100

    private class Selection(selected: Collection<Any?>) : CopyOnWriteArraySet<Any?>(selected) {
        /** Used on the main thread alone, like the list that is selected from. */
        var hidesNext = false

        override val size: Int get() {
            val hides = hidesNext
            hidesNext = false
            return if (hides) super.size.coerceAtMost(LIMIT - 1) else super.size
        }
    }

    override fun FeatureScope.install() {
        val selected = queries.field(MessageLimitQueries.Selected)
        before(MessageLimitQueries.Toggle) {
            val before = selected.get(receiver) as CopyOnWriteArraySet<*>
            val selection = before as? Selection ?: Selection(before).also { selected.set(receiver, it) }
            // One that is selected already goes, and nobody asks for the size but those who show it.
            selection.hidesNext = args[0] !in selection
        }
        after(MessageLimitQueries.Toggle) { (selected.get(receiver) as? Selection)?.hidesNext = false }
        for (method in queries.methods(MessageLimitQueries.SelectUpTo)) before(method) { args[0] = true }
    }
}
